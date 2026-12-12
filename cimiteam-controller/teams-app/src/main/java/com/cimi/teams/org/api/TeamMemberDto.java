package com.cimi.teams.org.api;

import java.time.LocalDateTime;

/**
 * 团队成员 DTO（对外公开契约）。
 *
 * @param id 成员 ID（{@code org_team_member.id}）
 * @param teamId 所属团队 ID
 * @param memberType 成员类型（{@code HUMAN} / {@code AGENT}）
 * @param userId 真人成员对应的平台用户 ID（Agent 为 {@code null}）
 * @param agentDefinitionId Agent 成员对应的 Agent 定义 ID（真人为 {@code null}）
 * @param displayName 团队内显示名
 * @param teamRole 团队角色（{@code OWNER} / {@code ADMIN} / {@code MEMBER} / {@code OBSERVER}）
 * @param leader 是否为团队 Leader
 * @param responsibility 职责说明
 * @param status 成员状态（{@code ACTIVE} / {@code PAUSED} / {@code REMOVED}）
 * @param joinedAt 加入时间
 * @param removedAt 移出时间
 * @param version 乐观锁版本号
 */
public record TeamMemberDto(
    String id,
    String teamId,
    String memberType,
    String userId,
    String agentDefinitionId,
    String displayName,
    String teamRole,
    boolean leader,
    String responsibility,
    String status,
    LocalDateTime joinedAt,
    LocalDateTime removedAt,
    Integer version) {}
