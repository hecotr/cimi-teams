package com.cimi.teams.event.api;

/**
 * 领域事件入库命令（对应 {@code ev_event_store}，EV-002）。
 *
 * @param type 事件类型（如 {@code task.status_changed}、{@code message.created}，必填）
 * @param schemaVersion 事件 Schema 版本（为空或小于 1 时默认 1）
 * @param aggregateType 聚合根类型（必填）
 * @param aggregateId 聚合根 ID（必填）
 * @param aggregateVersion 聚合根版本号（可选）
 * @param teamId 所属团队 ID（可选）
 * @param teamSessionId 所属协作会话 ID（可选）
 * @param taskId 关联任务 ID（可选）
 * @param actorId 操作者 ID（可选）
 * @param actorType 操作者类型（可选，如 {@code USER}/{@code AGENT}/{@code SYSTEM}）
 * @param payload 事件载荷 JSON 字符串（为空时默认 {@code "{}"}）
 * @param causationId 触发该事件的因果事件 ID（可选）
 * @param correlationId 业务关联链路 ID（可选）
 * @param traceId 分布式追踪 Trace ID（可选）
 */
public record RecordEventCommand(
    String type,
    Integer schemaVersion,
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
    String traceId) {}
