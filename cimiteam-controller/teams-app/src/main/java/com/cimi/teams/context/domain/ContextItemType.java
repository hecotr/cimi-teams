package com.cimi.teams.context.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 共享上下文条目类型枚举（对齐 CX-001 / CX-005 / CX-007）。 */
public enum ContextItemType {

  /** 任务或会话目标。 */
  GOAL,

  /** 团队或任务决策记录引用。 */
  DECISION,

  /** 已确认事实。 */
  FACT,

  /** 版本化产物引用。 */
  ARTIFACT_REF,

  /** 团队显式长期记忆条目。 */
  MEMORY,

  /** 绑定的知识库或文档资源。 */
  RESOURCE;

  /**
   * 解析上下文条目类型字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始条目类型字符串
   * @return 匹配的 {@link ContextItemType} 枚举项
   * @throws BizException 当为空或不在支持列表中时抛出 {@code COMMON_4000}
   */
  public static ContextItemType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "上下文条目类型不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (ContextItemType value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的上下文条目类型: " + raw);
  }
}
