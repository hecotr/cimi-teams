package com.cimi.teams.guard.domain;

import java.util.Objects;

/**
 * 防护准入判定领域结果值对象。
 *
 * @param allowed 是否允许唤醒
 * @param violationType 违规类型（放行时为 {@code null}）
 * @param reason 可读拦截原因（放行时为 {@code null}）
 * @param todoId 为团队负责人生成的 {@code GUARD_CONTINUE} 待办 ID（未生成时为 {@code null}）
 */
public record GuardCheckResult(
    boolean allowed, GuardViolationType violationType, String reason, String todoId) {

  /**
   * 构造放行结果。
   *
   * @return 允许唤醒的判定结果
   */
  public static GuardCheckResult allow() {
    return new GuardCheckResult(true, null, null, null);
  }

  /**
   * 构造拦截结果。
   *
   * @param violationType 违规类型（非空）
   * @param reason 拦截原因（非空）
   * @param todoId 可选真人确认待办 ID
   * @return 拒绝唤醒的判定结果
   */
  public static GuardCheckResult block(
      GuardViolationType violationType, String reason, String todoId) {
    Objects.requireNonNull(violationType, "violationType must not be null");
    Objects.requireNonNull(reason, "reason must not be null");
    return new GuardCheckResult(false, violationType, reason, todoId);
  }
}
