package com.cimi.teams.guard.api;

import java.time.LocalDateTime;

/**
 * 防护拦截事件记录 DTO，对应 {@code gd_guard_event} 表。
 *
 * @param id 防护事件主键 ID
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param rule 命中规则编码（{@code CHAIN_DEPTH}/{@code ROUND_TRIP}/{@code TASK_FENCE}/{@code CONCURRENCY}）
 * @param action 动作（{@code BLOCK}/{@code WARN}/{@code DEFER}）
 * @param subjectJson 上下文详情 JSON（成员、消息、阈值与当前值）
 * @param todoId 关联的 {@code GUARD_CONTINUE} 真人待办 ID
 * @param resolved 人工确认后是否已解决
 * @param createTime 创建时间（北京时间）
 */
public record GuardEventDto(
    String id,
    String teamId,
    String teamSessionId,
    String rule,
    String action,
    String subjectJson,
    String todoId,
    boolean resolved,
    LocalDateTime createTime) {}
