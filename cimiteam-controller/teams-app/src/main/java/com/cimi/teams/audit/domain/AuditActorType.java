package com.cimi.teams.audit.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 审计操作人类型枚举（对齐 {@code phase1-db-schema.md §16.2}）。 */
public enum AuditActorType {

  /** 平台真人用户。 */
  USER,

  /** 团队 Agent 成员。 */
  AGENT,

  /** 系统后台任务。 */
  SYSTEM;

  /**
   * 解析操作人类型字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始操作人类型
   * @return 匹配的 {@link AuditActorType} 枚举项
   */
  public static AuditActorType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "审计操作人类型 actorType 不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (AuditActorType value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的审计操作人类型: " + raw);
  }
}
