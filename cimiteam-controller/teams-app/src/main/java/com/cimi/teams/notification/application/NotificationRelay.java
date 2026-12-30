package com.cimi.teams.notification.application;

import com.cimi.teams.notification.domain.NotifySettings.Channel;

public interface NotificationRelay {
  record Reminder(
      String deliveryId,
      String userId,
      Channel channel,
      String notificationId,
      String category,
      String language,
      boolean overdue) {}

  boolean enabled();

  void send(Reminder reminder);
}
