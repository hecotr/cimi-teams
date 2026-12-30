package com.cimi.teams.notification.application;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.notification.api.NotificationCreatedEvent;
import com.cimi.teams.notification.api.RealtimeNotifications;
import com.cimi.teams.notification.domain.NotificationCategory;
import com.cimi.teams.notification.domain.NotifySettings.Channel;
import com.cimi.teams.notification.infrastructure.NotificationMapper;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ExternalNotifications {
  private final JdbcTemplate db;
  private final NotificationPreferences prefs;
  private final NotificationMapper notifications;
  private final IamFacade iam;
  private final StringRedisTemplate redis;
  private final NotificationRelay relay;

  public ExternalNotifications(
      JdbcTemplate db,
      NotificationPreferences prefs,
      NotificationMapper notifications,
      IamFacade iam,
      StringRedisTemplate redis,
      NotificationRelay relay) {
    this.db = db;
    this.prefs = prefs;
    this.notifications = notifications;
    this.iam = iam;
    this.redis = redis;
    this.relay = relay;
  }

  private static boolean overdue(String type) {
    return "TODO_OVERDUE_ESCALATED".equals(type);
  }

  @EventListener
  public void enqueue(NotificationCreatedEvent event) {
    if (!relay.enabled()) return;
    var settings = prefs.read(event.userId()).settings();
    for (var channel : List.of(Channel.EMAIL, Channel.ENTERPRISE_IM)) {
      if (!settings.allows(
          channel, NotificationCategory.parse(event.category()), event.occurredAt())) continue;
      db.update(
          """
          insert into nt_external_delivery(id,notification_id,channel,due_at,create_by,update_by)
          values(?,?,?,clock_timestamp()+? * interval '1 second',?,?)
          on conflict(notification_id,channel) do nothing
          """,
          IdGenerator.nextId(),
          event.notificationId(),
          channel.name(),
          overdue(event.type()) ? 0 : 45,
          event.userId(),
          event.userId());
    }
  }

  private record Job(String id, String notification, Channel channel, int attempt) {}

  // 单句领取，网络请求不占用数据库事务。超时未回写的任务可由其他调度节点重新领取。
  public int dispatch() {
    if (!relay.enabled()) return 0;
    int handled = 0;
    while (handled < 20 && !Thread.currentThread().isInterrupted()) {
      var job =
          db
              .query(
                  """
          update nt_external_delivery set status='SENDING',attempts=attempts+1,
          due_at=clock_timestamp()+interval '30 seconds',update_time=now()
          where id=(select id from nt_external_delivery where status in ('PENDING','SENDING')
          and due_at<=now() and is_delete=0 order by due_at,id limit 1 for update skip locked)
          returning id,notification_id,channel,attempts
          """,
                  (r, i) ->
                      new Job(
                          r.getString(1),
                          r.getString(2),
                          Channel.valueOf(r.getString(3)),
                          r.getInt(4)))
              .stream()
              .findFirst()
              .orElse(null);
      if (job == null) break;
      String result;
      try {
        result = job.attempt() > 5 ? "FAILED" : deliver(job);
      } catch (RuntimeException failure) {
        result = job.attempt() >= 5 ? "FAILED" : "PENDING";
        org.slf4j.LoggerFactory.getLogger(ExternalNotifications.class)
            .warn("外部提醒投递失败 id={} attempt={}", job.id(), job.attempt());
      }
      db.update(
          """
        update nt_external_delivery set status=?,due_at=clock_timestamp()+? * interval '1 second',update_time=now()
        where id=? and status='SENDING' and attempts=?
        """,
          result,
          30L << Math.min(4, job.attempt() - 1),
          job.id(),
          job.attempt());
      handled++;
    }
    return handled;
  }

  private String deliver(Job job) {
    var n = notifications.selectById(job.notification());
    if (n == null || !Integer.valueOf(0).equals(n.getIsRead())) return "SKIPPED";
    var settings = prefs.read(n.getUserId()).settings();
    if (!settings.allows(job.channel(), NotificationCategory.parse(n.getCategory()), Instant.now())
        || iam.findUserById(n.getUserId()).filter(u -> "ACTIVE".equals(u.status())).isEmpty())
      return "SKIPPED";
    boolean late = overdue(n.getType());
    if (!late
        && Boolean.TRUE.equals(redis.hasKey(RealtimeNotifications.ONLINE_PREFIX + n.getUserId())))
      return "SKIPPED";
    relay.send(
        new NotificationRelay.Reminder(
            job.id(),
            n.getUserId(),
            job.channel(),
            n.getId(),
            n.getCategory(),
            settings.language(),
            late));
    return "SENT";
  }
}
