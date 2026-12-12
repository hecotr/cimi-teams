package com.cimi.teams.im.domain;

/** Activation 终态枚举，用于流式草稿终止映射（R6）。 */
public enum ActivationTerminalState {
  /** 正常完成。 */
  SUCCEEDED,
  /** 主动让渡。 */
  YIELDED,
  /** 执行失败。 */
  FAILED,
  /** 已取消。 */
  CANCELLED,
  /** Worker 宕机由对账任务接管。 */
  WORKER_CRASHED
}
