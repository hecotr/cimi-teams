package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.notification.api.RealtimeNotifications;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnTeamsRole(TeamsRole.GATEWAY)
@ConditionalOnProperty(name = "teams.notification.relay-url")
class NotificationPresence {
  private final WsSessionPushPort sessions;
  private final StringRedisTemplate redis;

  NotificationPresence(WsSessionPushPort sessions, StringRedisTemplate redis) {
    this.sessions = sessions;
    this.redis = redis;
  }

  @Scheduled(fixedDelay = 10000)
  public void refresh() {
    for (String user : sessions.connectedUsers())
      redis
          .opsForValue()
          .set(RealtimeNotifications.ONLINE_PREFIX + user, "1", Duration.ofSeconds(30));
  }
}
