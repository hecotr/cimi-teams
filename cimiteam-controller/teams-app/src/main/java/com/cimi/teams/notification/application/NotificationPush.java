package com.cimi.teams.notification.application;

import com.cimi.teams.notification.api.NotificationCreatedEvent;
import com.cimi.teams.notification.api.RealtimeNotifications;
import com.cimi.teams.notification.domain.NotificationCategory;
import com.cimi.teams.notification.domain.NotifySettings.Channel;
import com.cimi.teams.notification.infrastructure.NotificationMapper;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class NotificationPush implements RealtimeNotifications {
  private final JdbcTemplate db;
  private final NotificationPreferences prefs;
  private final NotificationMapper mapper;
  private final ApplicationEventPublisher events;
  private final StringRedisTemplate redis;

  public NotificationPush(
      JdbcTemplate db,
      NotificationPreferences prefs,
      NotificationMapper mapper,
      ApplicationEventPublisher events,
      StringRedisTemplate redis) {
    this.db = db;
    this.prefs = prefs;
    this.mapper = mapper;
    this.events = events;
    this.redis = redis;
  }

  record Pending(String id, int count) {}

  @EventListener
  public void enqueue(NotificationCreatedEvent event) {
    var settings = prefs.read(event.userId()).settings();
    if (!settings.allows(
        Channel.WEBSOCKET, NotificationCategory.parse(event.category()), event.occurredAt()))
      return;
    // 消息级引用需要网关按会话校验。高优先级通知不等待聚合窗口。
    if (settings.batchSeconds() == 0
        || !"NORMAL".equals(event.priority())
        || "MESSAGE".equals(event.refType())
        || "CONVERSATION".equals(event.refType())) {
      events.publishEvent(new Pending(event.notificationId(), 1));
      return;
    }
    db.update(
        """
     insert into nt_push_batch(id,user_id,category,type,due_at,notification_ids,create_by,update_by)
     values(?,?,?,?,clock_timestamp()+? * interval '1 second',array[?],?,?)
     on conflict(user_id,category,type) do update set
     notification_ids=nt_push_batch.notification_ids || excluded.notification_ids,update_time=now()
     """,
        IdGenerator.nextId(),
        event.userId(),
        event.category(),
        event.type(),
        settings.batchSeconds(),
        event.notificationId(),
        event.userId(),
        event.userId());
  }

  @Transactional
  public int flush() {
    var batch =
        db.query(
            """
     with due as (delete from nt_push_batch where id in (
       select id from nt_push_batch where due_at<=now() order by due_at limit 100 for update skip locked
     ) returning id,user_id,notification_ids)
     select distinct on (due.id) n.id,count(*) over(partition by due.id)
     from due cross join lateral unnest(due.notification_ids) with ordinality as item(id,pos)
     join nt_notification n on n.id=item.id
     where n.user_id=due.user_id and n.is_read=0 and n.is_delete=0
     order by due.id,item.pos desc
     """,
            (rs, i) -> new Pending(rs.getString(1), rs.getInt(2)));
    batch.forEach(events::publishEvent);
    return batch.size();
  }

  @TransactionalEventListener
  public void afterCommit(Pending pending) {
    try {
      redis.convertAndSend(TOPIC, pending.id() + ":" + pending.count());
    } catch (RuntimeException e) {
      LoggerFactory.getLogger(NotificationPush.class).warn("实时提醒发布失败，站内通知已保留 id={}", pending.id());
    }
  }

  @Override
  public Optional<Delivery> resolve(String id, int count) {
    var n = mapper.selectById(id);
    if (n == null
        || count < 1
        || !Integer.valueOf(0).equals(n.getIsRead())
        || !prefs
            .read(n.getUserId())
            .settings()
            .allows(Channel.WEBSOCKET, NotificationCategory.parse(n.getCategory()), Instant.now()))
      return Optional.empty();
    return Optional.of(
        new Delivery(
            n.getUserId(),
            new Notice(
                id, n.getType(), n.getTitle(), n.getRefType(), n.getRefId(), n.getLink(), count)));
  }
}
