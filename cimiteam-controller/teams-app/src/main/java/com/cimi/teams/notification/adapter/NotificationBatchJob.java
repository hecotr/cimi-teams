package com.cimi.teams.notification.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.notification.application.NotificationPush;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
class NotificationBatchJob {
  private final NotificationPush push;

  NotificationBatchJob(NotificationPush push) {
    this.push = push;
  }

  @Scheduled(fixedDelayString = "${teams.notification.flush-ms:1000}")
  public void flush() {
    push.flush();
  }
}
