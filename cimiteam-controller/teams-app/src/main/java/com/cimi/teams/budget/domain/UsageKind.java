package com.cimi.teams.budget.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 用量账本记账类型枚举（对齐 {@code phase1-db-schema.md §15.3}）。 */
public enum UsageKind {

  /** Agent Turn 或 Fast Path 单轮执行消耗。 */
  TURN,

  /** 会话分段摘要生成消耗。 */
  SUMMARY;

  /**
   * 解析记账类型字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始记账类型字符串
   * @return 匹配的 {@link UsageKind} 枚举项
   * @throws BizException 当为空或不在支持列表中时抛出 {@code COMMON_4000}
   */
  public static UsageKind parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "用量记账类型 kind 不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (UsageKind value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的用量记账类型: " + raw);
  }
}
