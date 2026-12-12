package com.cimi.teams.approval.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 人工验收记录状态枚举（{@code phase1-db-schema.md §11.4}，TD-033 ~ TD-037）。 */
public enum AcceptanceStatus {

  /** 等待人工验收。 */
  PENDING,

  /** 验收通过。 */
  PASSED,

  /** 验收驳回（触发返工）。 */
  REJECTED,

  /** 已被新提交的产物版本轮次取代（版本隔离，TD-034）。 */
  SUPERSEDED;

  /**
   * 解析验收状态字符串（大小写不敏感）。
   *
   * @param raw 原始状态字符串
   * @return 解析后的验收状态枚举
   * @throws BizException 状态为空或不合法时抛出 {@code COMMON_4000}
   */
  public static AcceptanceStatus parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "验收状态不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (AcceptanceStatus value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的验收状态: " + raw);
  }
}
