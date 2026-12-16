package com.cimi.teams.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.notification.domain.NotifySettings.Channel;
import com.cimi.teams.platform.core.error.BizException;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NotifySettingsTest {
  private NotifySettings settings(int start, int end) {
    return new NotifySettings(
        "zh-CN",
        "Asia/Shanghai",
        LocalTime.of(start, 0),
        LocalTime.of(end, 0),
        Map.of(Channel.WEBSOCKET, Set.of(NotificationCategory.TODO)),
        10);
  }

  @Test
  void overnightUsesLocalTimeWithExclusiveEnd() {
    var s = settings(22, 7);
    s.validate();
    assertThat(
            s.allows(
                Channel.WEBSOCKET,
                NotificationCategory.TODO,
                Instant.parse("2026-12-14T14:00:00Z")))
        .isFalse();
    assertThat(
            s.allows(
                Channel.WEBSOCKET,
                NotificationCategory.TODO,
                Instant.parse("2026-12-14T22:59:59Z")))
        .isFalse();
    assertThat(
            s.allows(
                Channel.WEBSOCKET,
                NotificationCategory.TODO,
                Instant.parse("2026-12-14T23:00:00Z")))
        .isTrue();
  }

  @Test
  void sameDayCategoryAndChannelAreIndependent() {
    var s = settings(12, 14);
    assertThat(
            s.allows(
                Channel.WEBSOCKET,
                NotificationCategory.TODO,
                Instant.parse("2026-12-14T05:00:00Z")))
        .isFalse();
    var now = Instant.parse("2026-12-14T07:00:00Z");
    assertThat(s.allows(Channel.WEBSOCKET, NotificationCategory.TODO, now)).isTrue();
    assertThat(s.allows(Channel.WEBSOCKET, NotificationCategory.TASK, now)).isFalse();
    assertThat(s.allows(Channel.EMAIL, NotificationCategory.TODO, now)).isFalse();
    assertThatThrownBy(() -> settings(8, 8).validate()).isInstanceOf(BizException.class);
    assertThatThrownBy(
            () -> new NotifySettings("zh-CN", "unknown", null, null, Map.of(), 0).validate())
        .isInstanceOf(BizException.class);
  }
}
