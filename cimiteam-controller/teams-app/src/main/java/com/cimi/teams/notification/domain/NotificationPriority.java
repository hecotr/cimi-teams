package com.cimi.teams.notification.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 站内通知优先级枚举。
 *
 * <p>纯 Java 领域值对象，标识通知的紧急程度。
 */
public enum NotificationPriority {

  /** 普通优先级（默认）。 */
  NORMAL,

  /** 高优先级（例如待办即将逾期、关键审批）。 */
  HIGH,

  /** 紧急优先级（例如待办升级、Guard 阻断）。 */
  URGENT;

  /**
   * 解析通知优先级；当输入为 {@code null} 或空白时默认返回 {@link #NORMAL}。
   *
   * @param raw 原始优先级编码
   * @return 解析后的 {@link NotificationPriority}
   * @throws BizException 当优先级值不合法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static NotificationPriority parseOrDefault(String raw) {
    if (raw == null || raw.isBlank()) {
      return NORMAL;
    }
    try {
      return NotificationPriority.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的通知优先级：" + raw);
    }
  }
}
