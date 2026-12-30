package com.cimi.teams.context.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 共享上下文条目的作用域类型枚举。 */
public enum ContextScopeType {

  /** 会话级上下文。 */
  CONVERSATION,

  /** 团队级上下文。 */
  TEAM,

  /** 任务级上下文。 */
  TASK,

  /** 协作会话级上下文。 */
  SESSION;

  /**
   * 解析作用域类型字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始作用域类型字符串
   * @return 匹配的 {@link ContextScopeType} 枚举项
   * @throws BizException 当为空或不在支持列表中时抛出 {@code COMMON_4000}
   */
  public static ContextScopeType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "上下文作用域类型不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (ContextScopeType value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的上下文作用域类型: " + raw);
  }
}
