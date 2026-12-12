package com.cimi.teams.ops.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 死信记录处理状态枚举（纯 Java 领域枚举，禁止引入任何框架依赖）。
 *
 * <p>对齐 {@code phase1-db-schema.md §16.3}，支持待处理（{@code NEW}）及终态（{@code RESOLVED} / {@code REPLAYED}
 * / {@code IGNORED}）。
 */
public enum DeadLetterStatus {

  /** 新写入待处理。 */
  NEW,

  /** 已人工确认解决。 */
  RESOLVED,

  /** 已重放成功。 */
  REPLAYED,

  /** 已人工忽略。 */
  IGNORED;

  /**
   * 解析状态字符串。
   *
   * @param raw 原始状态字符串
   * @return 对应枚举值
   * @throws BizException 非法状态抛出 {@code COMMON_4000}
   */
  public static DeadLetterStatus parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "死信状态不能为空");
    }
    try {
      return DeadLetterStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的死信状态: " + raw);
    }
  }

  /**
   * 解析解决动作的目标终态（为空时默认 {@link #RESOLVED}，不允许目标状态为 {@link #NEW}）。
   *
   * @param raw 目标终态字符串（可空）
   * @return 合法终态枚举
   */
  public static DeadLetterStatus parseResolution(String raw) {
    if (raw == null || raw.isBlank()) {
      return RESOLVED;
    }
    DeadLetterStatus status = parse(raw);
    if (!status.isTerminal()) {
      throw new BizException(CommonErrorCode.COMMON_4221, "死信解决目标状态必须为终态");
    }
    return status;
  }

  /**
   * 判断当前状态是否为已处理终态。
   *
   * @return 非 {@link #NEW} 时返回 {@code true}
   */
  public boolean isTerminal() {
    return this != NEW;
  }
}
