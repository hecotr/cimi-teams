package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.notification.api.RealtimeNotifications;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
@ConditionalOnTeamsRole(TeamsRole.GATEWAY)
public class NotificationGateway {
  private final RealtimeNotifications notifications;
  private final WsSessionPushPort ws;
  private final JdbcTemplate db;

  public NotificationGateway(
      RealtimeNotifications notifications, WsSessionPushPort ws, JdbcTemplate db) {
    this.notifications = notifications;
    this.ws = ws;
    this.db = db;
  }

  @Bean
  RedisMessageListenerContainer notificationListener(RedisConnectionFactory connection) {
    var container = new RedisMessageListenerContainer();
    container.setConnectionFactory(connection);
    container.addMessageListener(
        (message, pattern) -> accept(new String(message.getBody(), StandardCharsets.UTF_8)),
        new ChannelTopic(RealtimeNotifications.TOPIC));
    return container;
  }

  public void accept(String signal) {
    int split = signal.indexOf(':');
    if (split <= 0 || split > 64) return;
    int count;
    try {
      count = Integer.parseInt(signal.substring(split + 1));
    } catch (NumberFormatException e) {
      return;
    }
    notifications
        .resolve(signal.substring(0, split), count)
        .ifPresent(
            delivery -> {
              var n = delivery.notification();
              if ("MESSAGE".equals(n.refType())
                  && !Boolean.TRUE.equals(
                      db.queryForObject(
                          """
        select exists(select 1 from im_message msg join im_conversation c on c.id=msg.conversation_id
        join im_conversation_member m on m.conversation_id=c.id
        where msg.id=? and msg.status='NORMAL' and msg.is_delete=0 and c.is_delete=0 and msg.visibility_scope='CONVERSATION'
        and m.user_id=? and m.status='ACTIVE' and m.is_delete=0 and not m.muted
        and (c.history_visibility='ALL' or msg.seq>=m.joined_seq))
        """,
                          Boolean.class,
                          n.refId(),
                          delivery.userId()))) return;
              if ("CONVERSATION".equals(n.refType())
                  && !Boolean.TRUE.equals(
                      db.queryForObject(
                          """
       select exists(select 1 from im_conversation_member where conversation_id=? and user_id=? and status='ACTIVE' and is_delete=0 and not muted)
       """,
                          Boolean.class,
                          n.refId(),
                          delivery.userId()))) return;
              ws.sendToUser(delivery.userId(), null, "NOTIFY", null, Map.of("notification", n));
            });
  }
}
