package com.cimi.teams.platform.data.idempotency;

/**
 * 幂等记录处理状态枚举。
 *
 * <p>对齐 {@code phase1-db-schema.md §17.3} 中 {@code idempotency_record.status} 字段取值。
 */
public enum IdempotencyStatus {

  /** 请求正在处理中。 */
  PROCESSING,

  /** 请求已完成并持久化响应快照。 */
  DONE
}
