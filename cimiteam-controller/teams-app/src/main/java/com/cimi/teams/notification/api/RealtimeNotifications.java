package com.cimi.teams.notification.api;

import java.util.Optional;

public interface RealtimeNotifications {
  String ONLINE_PREFIX = "teams:notification:online:";
  String TOPIC = "teams:notification:ready";

  record Notice(
      String id, String type, String title, String refType, String refId, String link, int count) {}

  record Delivery(String userId, Notice notification) {}

  Optional<Delivery> resolve(String id, int count);
}
