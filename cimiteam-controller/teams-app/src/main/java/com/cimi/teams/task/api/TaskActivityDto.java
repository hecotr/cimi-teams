package com.cimi.teams.task.api;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 任务变更历史与活动记录 DTO（TK-010）。
 *
 * @param id 记录 ID
 * @param taskId 任务 ID
 * @param rootId 根任务 ID
 * @param operation 操作类型
 * @param changes 字段变更明细列表（{@code [{field, from, to}]}）
 * @param actorId 操作者 ID
 * @param actorType 操作者类型（{@code USER} / {@code AGENT} / {@code SYSTEM}）
 * @param source 操作来源（{@code WEB} / {@code MCP} / {@code RULE}）
 * @param activationId 关联 Activation ID（Agent 操作时）
 * @param createTime 创建时间
 */
public record TaskActivityDto(
    String id,
    String taskId,
    String rootId,
    String operation,
    List<Map<String, Object>> changes,
    String actorId,
    String actorType,
    String source,
    String activationId,
    LocalDateTime createTime) {}
