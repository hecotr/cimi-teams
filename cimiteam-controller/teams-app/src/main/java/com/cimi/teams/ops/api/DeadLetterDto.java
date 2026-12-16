package com.cimi.teams.ops.api;

import java.time.LocalDateTime;

/**
 * 死信记录 DTO（对外公开契约，{@code phase1-db-schema.md §16.3}，OPS-005 / OPS-006）。
 *
 * @param id 死信记录主键 ID
 * @param consumer 消费者名称
 * @param topic Kafka Topic 名称
 * @param partitionNo 分区号
 * @param offsetNo 位移号
 * @param messageKey 消息键
 * @param eventId 领域事件 ID
 * @param payload 原始消息 JSON 载荷
 * @param errorMessage 异常错误摘要
 * @param attempts 已重试次数
 * @param status 状态（{@code NEW} / {@code RESOLVED} / {@code REPLAYED} / {@code IGNORED}）
 * @param handledBy 处理人 ID
 * @param handledAt 处理时间（北京时间）
 * @param createTime 创建时间（北京时间）
 * @param updateTime 最后更新时间（北京时间）
 */
public record DeadLetterDto(
    String id,
    String consumer,
    String topic,
    int partitionNo,
    long offsetNo,
    String messageKey,
    String eventId,
    String payload,
    String errorMessage,
    int attempts,
    String status,
    String handledBy,
    LocalDateTime handledAt,
    LocalDateTime createTime,
    LocalDateTime updateTime) {}
