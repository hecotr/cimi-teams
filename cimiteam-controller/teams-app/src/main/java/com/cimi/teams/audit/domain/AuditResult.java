package com.cimi.teams.audit.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 审计执行结果枚举（对齐 {@code phase1-db-schema.md §16.2}）。 */
public enum AuditResult {

  /** 执行成功。 */
  SUCCESS,

  /** 鉴权或策略拒绝。 */
  DENIED,

  /** 执行失败。 */
  FAILED;

  /**
   * 解析审计执行结果字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始执行结果
   * @return 匹配的 {@link AuditResult} 枚举项
   */
  public static AuditResult parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "审计执行结果 result 不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (AuditResult value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的审计执行结果: " + raw);
  }
}
