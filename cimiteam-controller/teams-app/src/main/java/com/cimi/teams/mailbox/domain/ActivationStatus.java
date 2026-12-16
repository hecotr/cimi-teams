package com.cimi.teams.mailbox.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * Activation 生命周期状态枚举（对齐 {@code mb_activation.status} 与 R7 / R19 / R20）。
 *
 * <p>{@link #CLAIMED} 由 Java 在领取待办时写入；{@link #SUBMITTED}、{@link #RUNNING}、{@link #UNKNOWN} 由 Worker
 * 周期上报；{@link #SUCCEEDED}、{@link #FAILED}、{@link #CANCELLED}、{@link #YIELDED} 为终态。
 */
public enum ActivationStatus {

  /** Java 领取成功并签发租约后的初始态。 */
  CLAIMED,

  /** Worker 已提交至执行提供方（如 ACP）。 */
  SUBMITTED,

  /** Worker 正在活跃执行 Turn。 */
  RUNNING,

  /** 正常完成（终态）。 */
  SUCCEEDED,

  /** 执行失败（终态，是否可重试由 {@code retryable} 字段表达）。 */
  FAILED,

  /** 被人工取消或级联中止（终态）。 */
  CANCELLED,

  /** 合作式让出结束本轮（终态，R19 允许推进 {@code consumed_seq}）。 */
  YIELDED,

  /** Worker 断连或状态未知，等待 {@code ReportAlive} 对账（非终态，R20）。 */
  UNKNOWN;

  /**
   * 判断是否为终态（R7 CompleteTurn 非终态 CAS 判定依据）。
   *
   * @return 终态返回 {@code true}
   */
  public boolean isTerminal() {
    return this == SUCCEEDED || this == FAILED || this == CANCELLED || this == YIELDED;
  }

  /**
   * 判断是否为在途状态（非终态）。
   *
   * @return 在途返回 {@code true}
   */
  public boolean isInFlight() {
    return !isTerminal();
  }

  /**
   * 按名称解析 Activation 状态。
   *
   * @param raw 原始状态字符串
   * @return 匹配的状态枚举，不合法时返回 {@link Optional#empty()}
   */
  public static Optional<ActivationStatus> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (ActivationStatus status : values()) {
      if (status.name().equals(normalized)) {
        return Optional.of(status);
      }
    }
    return Optional.empty();
  }
}
