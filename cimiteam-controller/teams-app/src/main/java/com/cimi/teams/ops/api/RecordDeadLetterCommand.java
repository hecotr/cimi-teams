package com.cimi.teams.ops.api;

/**
 * 死信落库记录命令（OPS-005 / OPS-006）。
 *
 * @param consumer 消费者名称（必填）
 * @param topic Kafka Topic（必填）
 * @param partitionNo 分区号（非负）
 * @param offsetNo 位移号（非负）
 * @param messageKey 消息键（可选）
 * @param eventId 关联事件 ID（可选）
 * @param payload 原始消息 JSON 载荷（可选）
 * @param errorMessage 异常错误信息（可选）
 * @param attempts 重试次数（为空或小于 1 时默认 1）
 */
public record RecordDeadLetterCommand(
    String consumer,
    String topic,
    int partitionNo,
    long offsetNo,
    String messageKey,
    String eventId,
    String payload,
    String errorMessage,
    Integer attempts) {}
