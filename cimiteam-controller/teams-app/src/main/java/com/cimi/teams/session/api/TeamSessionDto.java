package com.cimi.teams.session.api;

import java.time.LocalDateTime;

/**
 * 团队协作会话 DTO（对外公开契约）。
 *
 * @param id 协作会话 ID
 * @param teamId 所属团队 ID
 * @param kind 会话类型（{@code DISCUSSION} / {@code TASK}）
 * @param teamVersionId 启动时使用的团队配置版本 ID
 * @param collabDefinitionVersionId 启动时使用的协作定义版本 ID
 * @param snapshotJson 运行快照 JSON
 * @param rootTaskId 根任务 ID（{@code TASK} 会话必填）
 * @param conversationId 绑定的 IM 会话 ID
 * @param status 会话状态（{@code ACTIVE} / {@code PAUSED} / {@code COMPLETED} / {@code CANCELLED} /
 *     {@code ARCHIVED}）
 * @param agentTurnCount 已发生的 Agent Turn 数
 * @param closedAt 关闭时间
 * @param version 乐观锁版本号
 * @param createTime 创建时间（北京时间）
 * @param updateTime 最后修改时间（北京时间）
 */
public record TeamSessionDto(
    String id,
    String teamId,
    String kind,
    String teamVersionId,
    String collabDefinitionVersionId,
    String snapshotJson,
    String rootTaskId,
    String conversationId,
    String status,
    int agentTurnCount,
    LocalDateTime closedAt,
    Integer version,
    LocalDateTime createTime,
    LocalDateTime updateTime) {}
