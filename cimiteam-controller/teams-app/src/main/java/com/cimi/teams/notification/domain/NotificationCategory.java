package com.cimi.teams.notification.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 站内通知类别枚举（NT-001 ~ NT-002）。
 *
 * <p>纯 Java 领域值对象，用于通知分类展示与按类别筛选。
 */
public enum NotificationCategory {

  /** 待办提醒（待办指派、即将逾期、逾期升级）。 */
  TODO,

  /** 会话或任务中的 @ 提及提醒。 */
  MENTION,

  /** 任务指派、状态变更与验收结果提醒。 */
  TASK,

  /** 审批请求与审批决定提醒。 */
  APPROVAL,

  /** 系统级通知（成员变更、Guard 阻断、授权变化等）。 */
  SYSTEM;

  /**
   * 解析并校验通知类别字符串（忽略大小写与首尾空白）。
   *
   * @param raw 原始类别编码
   * @return 解析后的 {@link NotificationCategory}
   * @throws BizException 当类别为空或非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static NotificationCategory parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知类别不能为空");
    }
    try {
      return NotificationCategory.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的通知类别：" + raw);
    }
  }
}
