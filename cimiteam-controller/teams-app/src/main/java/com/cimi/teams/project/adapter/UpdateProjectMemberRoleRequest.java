package com.cimi.teams.project.adapter;

import jakarta.validation.constraints.NotBlank;

/**
 * 修改项目成员角色 HTTP 请求体（{@code PATCH /api/v1/projects/{id}/members/{userId}}）。
 *
 * @param role 目标项目角色（{@code OWNER} / {@code ADMIN} / {@code MEMBER}）
 */
public record UpdateProjectMemberRoleRequest(@NotBlank(message = "角色不能为空") String role) {}
