package com.cimi.teams.workspace.adapter;

/**
 * 更新产物属性请求体（{@code PATCH /api/v1/artifacts/{id}}）。
 *
 * @param description 新描述（可选）
 * @param visibility 新可见范围（{@code TASK_MEMBERS} / {@code TEAM}，可选）
 * @param expectedVersion 乐观锁期望版本号（可选）
 */
public record UpdateArtifactRequest(
    String description, String visibility, Integer expectedVersion) {}
