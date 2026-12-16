package com.cimi.teams.notification.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.notification.application.ExternalNotifications;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
@ConditionalOnProperty(name = "teams.notification.relay-url")
class ExternalNotificationJob {
  private final ExternalNotifications delivery;

  ExternalNotificationJob(ExternalNotifications delivery) {
    this.delivery = delivery;
  }

  @Scheduled(fixedDelayString = "${teams.notification.delivery-ms:5000}")
  public void flush() {
    delivery.dispatch();
  }
}
