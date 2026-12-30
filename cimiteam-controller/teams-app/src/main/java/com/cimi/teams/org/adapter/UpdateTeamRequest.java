package com.cimi.teams.org.adapter;

import jakarta.validation.constraints.Size;

/**
 * 修改团队基本信息请求体（{@code PATCH /api/v1/teams/{id}}）。
 *
 * @param name 新名称（可选）
 * @param description 新描述（可选）
 * @param icon 新图标（可选）
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record UpdateTeamRequest(
    @Size(max = 64, message = "团队名称长度不能超过 64") String name,
    @Size(max = 2000, message = "团队描述长度不能超过 2000") String description,
    @Size(max = 256, message = "团队图标长度不能超过 256") String icon,
    Integer expectedVersion) {}
