package com.cimi.teams.audit.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 审计调用来源枚举（对齐 {@code phase1-db-schema.md §16.2}）。 */
public enum AuditSource {

  /** Web REST 接口。 */
  WEB,

  /** Agent MCP 工具调用。 */
  MCP,

  /** Worker gRPC 调用。 */
  GRPC,

  /** 系统内部调度或事件触发。 */
  SYSTEM;

  /**
   * 解析调用来源字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始调用来源
   * @return 匹配的 {@link AuditSource} 枚举项
   */
  public static AuditSource parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "审计调用来源 source 不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (AuditSource value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的审计调用来源: " + raw);
  }
}
