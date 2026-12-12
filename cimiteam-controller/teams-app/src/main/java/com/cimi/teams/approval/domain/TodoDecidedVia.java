package com.cimi.teams.approval.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 待办处理来源入口枚举（TD-003 多入口唯一决定）。 */
public enum TodoDecidedVia {

  /** 个人工作台入口。 */
  WORKBENCH,

  /** 群聊 / 任务会话内卡片入口。 */
  IM_CARD,

  /** Cimi Pack 外部回调入口（OP-006）。 */
  PACK,

  /** 系统自动处理入口（如超时或自动验收）。 */
  SYSTEM;

  /**
   * 解析处理入口字符串，为空时默认返回 {@link #WORKBENCH}。
   *
   * @param raw 原始入口字符串
   * @return 解析后的入口枚举
   * @throws BizException 入口不合法时抛出 {@code COMMON_4000}
   */
  public static TodoDecidedVia parseOrDefault(String raw) {
    if (raw == null || raw.isBlank()) {
      return WORKBENCH;
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (TodoDecidedVia value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的处理入口: " + raw);
  }
}
