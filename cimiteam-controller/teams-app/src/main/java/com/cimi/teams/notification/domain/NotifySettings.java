package com.cimi.teams.notification.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public record NotifySettings(
    String language,
    String zone,
    LocalTime quietStart,
    LocalTime quietEnd,
    Map<Channel, Set<NotificationCategory>> channels,
    int batchSeconds) {
  public enum Channel {
    WEBSOCKET,
    EMAIL,
    ENTERPRISE_IM
  }

  public static NotifySettings defaults() {
    return new NotifySettings(
        "zh-CN",
        "Asia/Shanghai",
        null,
        null,
        Map.of(Channel.WEBSOCKET, EnumSet.allOf(NotificationCategory.class)),
        0);
  }

  public void validate() {
    if (language == null
        || language.length() > 35
        || !language.matches("[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})*")
        || Locale.forLanguageTag(language).getLanguage().isEmpty()
        || zone == null
        || !ZoneId.getAvailableZoneIds().contains(zone)
        || (quietStart == null) != (quietEnd == null)
        || (quietStart != null && quietStart.equals(quietEnd))
        || channels == null
        || channels.entrySet().stream()
            .anyMatch(
                e ->
                    e.getKey() == null
                        || e.getValue() == null
                        || e.getValue().stream().anyMatch(java.util.Objects::isNull))
        || batchSeconds < 0
        || batchSeconds > 300)
      throw new BizException(CommonErrorCode.COMMON_4000, "请检查语言、时区、免打扰时段、通知渠道和聚合秒数");
  }

  public boolean allows(Channel channel, NotificationCategory category, Instant now) {
    if (!channels.getOrDefault(channel, Set.of()).contains(category)) return false;
    if (quietStart == null) return true;
    var time = now.atZone(ZoneId.of(zone)).toLocalTime();
    boolean afterStart = !time.isBefore(quietStart);
    boolean beforeEnd = time.isBefore(quietEnd);
    return !(quietStart.isBefore(quietEnd) ? afterStart && beforeEnd : afterStart || beforeEnd);
  }
}
