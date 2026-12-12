package com.cimi.teams.event.api;

import java.time.LocalDateTime;

/**
 * 领域事件记录数据传输对象（对应 {@code ev_event_store}，EV-002）。
 *
 * @param id 事件主键 ID（即 {@code event_id}）
 * @param type 事件类型
 * @param schemaVersion 事件 Schema 版本
 * @param aggregateType 聚合根类型
 * @param aggregateId 聚合根 ID
 * @param aggregateVersion 聚合根版本号
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param taskId 关联任务 ID
 * @param actorId 操作者 ID
 * @param actorType 操作者类型
 * @param payload 事件载荷 JSON 字符串
 * @param causationId 因果事件 ID
 * @param correlationId 关联链路 ID
 * @param traceId 分布式追踪 Trace ID
 * @param createTime 记录时间（北京时间）
 */
public record EventRecordDto(
    String id,
    String type,
    int schemaVersion,
    String aggregateType,
    String aggregateId,
    Integer aggregateVersion,
    String teamId,
    String teamSessionId,
    String taskId,
    String actorId,
    String actorType,
    String payload,
    String causationId,
    String correlationId,
    String traceId,
    LocalDateTime createTime) {}
