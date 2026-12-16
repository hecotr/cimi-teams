package com.cimi.teams.workspace.api;

import java.time.LocalDateTime;

/**
 * 产物 DTO（{@code phase1-api.md §1 Artifact}）。
 *
 * @param id 产物 ID（{@code ws_artifact.id}）
 * @param teamId 所属团队 ID
 * @param taskId 所属任务 ID（可为子任务）
 * @param rootTaskId 所属根任务 ID
 * @param name 产物名称
 * @param description 产物描述
 * @param visibility 可见范围（{@code TASK_MEMBERS} / {@code TEAM}）
 * @param latestVersionNo 最新版本号
 * @param latestVersion 最新版本详情（尚未发布版本时为 {@code null}）
 * @param createdByMemberId 创建者成员 ID
 * @param createTime 创建时间（北京时间）
 * @param version 乐观锁版本号
 */
public record ArtifactDto(
    String id,
    String teamId,
    String taskId,
    String rootTaskId,
    String name,
    String description,
    String visibility,
    int latestVersionNo,
    ArtifactVersionDto latestVersion,
    String createdByMemberId,
    LocalDateTime createTime,
    Integer version) {}
