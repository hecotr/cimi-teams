package com.cimi.teams.project.api;

import java.time.LocalDateTime;

/**
 * 项目成员视图 DTO。
 *
 * @param id 成员记录 ID（32 位无横线 UUID）
 * @param projectId 所属项目 ID
 * @param userId 用户 ID
 * @param role 项目角色（{@code OWNER} / {@code ADMIN} / {@code MEMBER}）
 * @param joinedAt 加入时间（北京时间）
 */
public record ProjectMemberDto(
    String id, String projectId, String userId, String role, LocalDateTime joinedAt) {}
