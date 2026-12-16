package com.cimi.teams.platform.data.idempotency;

import java.util.Objects;

/**
 * 幂等检查与占位结果。
 *
 * @param outcome 检查结果类型
 * @param record 对应的幂等记录实体
 */
public record IdempotencyCheckResult(Outcome outcome, IdempotencyRecordEntity record) {

  /** 紧凑构造器：校验参数非空。 */
  public IdempotencyCheckResult {
    Objects.requireNonNull(outcome, "outcome must not be null");
    Objects.requireNonNull(record, "record must not be null");
  }

  /**
   * 构造「新占位成功」结果。
   *
   * @param record 新写入的 {@code PROCESSING} 记录
   * @return 检查结果
   */
  public static IdempotencyCheckResult acquired(IdempotencyRecordEntity record) {
    return new IdempotencyCheckResult(Outcome.ACQUIRED, record);
  }

  /**
   * 构造「命中已完成结果可回放」结果。
   *
   * @param record 已完成的 {@code DONE} 记录
   * @return 检查结果
   */
  public static IdempotencyCheckResult replay(IdempotencyRecordEntity record) {
    return new IdempotencyCheckResult(Outcome.REPLAY, record);
  }

  /**
   * 构造「相同请求仍在处理中」结果。
   *
   * @param record 处理中的 {@code PROCESSING} 记录
   * @return 检查结果
   */
  public static IdempotencyCheckResult inProgress(IdempotencyRecordEntity record) {
    return new IdempotencyCheckResult(Outcome.IN_PROGRESS, record);
  }

  /** 幂等检查结果枚举。 */
  public enum Outcome {
    /** 首次请求，占位成功，调用方应继续执行业务逻辑并在结束后调用完成写入。 */
    ACQUIRED,

    /** 重复请求且首次已执行完成，可直接回放缓存响应。 */
    REPLAY,

    /** 重复请求但首次仍在处理中。 */
    IN_PROGRESS
  }
}
