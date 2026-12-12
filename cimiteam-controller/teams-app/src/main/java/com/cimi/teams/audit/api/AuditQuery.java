package com.cimi.teams.audit.api;

import java.time.LocalDateTime;

/**
 * 审计日志多维查询条件（AD-009）。
 *
 * @param actorId 按操作人 ID 筛选（可选）
 * @param resourceType 按资源类型筛选（可选）
 * @param resourceId 按资源 ID 筛选（可选）
 * @param action 按动作编码筛选（可选）
 * @param teamId 按团队 ID 筛选（可选）
 * @param result 按执行结果筛选（{@code SUCCESS}/{@code DENIED}/{@code FAILED}，可选）
 * @param fromTime 起始时间（含，北京时间，可选）
 * @param toTime 结束时间（含，北京时间，可选）
 * @param limit 返回条数上限（为空或非正数时默认 50，最大 200）
 */
public record AuditQuery(
    String actorId,
    String resourceType,
    String resourceId,
    String action,
    String teamId,
    String result,
    LocalDateTime fromTime,
    LocalDateTime toTime,
    Integer limit) {}
