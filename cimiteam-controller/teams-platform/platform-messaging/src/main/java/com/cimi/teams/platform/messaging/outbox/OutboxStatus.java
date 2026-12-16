package com.cimi.teams.platform.messaging.outbox;

/** Outbox 事件投递状态枚举，对应 {@code outbox_event.status} 字段。 */
public enum OutboxStatus {

  /** 待投递（含首次入队与失败后等待退避重试的事件）。 */
  PENDING,

  /** 已成功投递至 Kafka。 */
  SENT,

  /** 达到最大重试次数后转入死信状态，需人工或运维介入排查。 */
  DEAD
}
