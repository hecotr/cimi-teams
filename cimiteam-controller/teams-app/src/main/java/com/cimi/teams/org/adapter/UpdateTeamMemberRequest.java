package com.cimi.teams.org.adapter;

import jakarta.validation.constraints.Size;

/**
 * 更新团队成员请求体（{@code PATCH /api/v1/teams/{id}/members/{memberId}}）。
 *
 * @param displayName 新显示名（可选）
 * @param teamRole 新角色（可选）
 * @param responsibility 新职责说明（可选）
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record UpdateTeamMemberRequest(
    @Size(max = 64, message = "成员显示名长度不能超过 64") String displayName,
    String teamRole,
    @Size(max = 2000, message = "成员职责说明长度不能超过 2000") String responsibility,
    Integer expectedVersion) {}
