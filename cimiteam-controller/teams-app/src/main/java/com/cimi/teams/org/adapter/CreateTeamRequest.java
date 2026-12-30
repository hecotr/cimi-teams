package com.cimi.teams.org.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建团队请求体（{@code POST /api/v1/teams}）。
 *
 * @param projectId 所属项目 ID
 * @param name 团队名称
 * @param description 团队描述（可选）
 * @param icon 图标 URL 或内置图标编码（可选）
 * @param collabDefinitionId 协作定义 ID（可选）
 */
public record CreateTeamRequest(
    @NotBlank(message = "所属项目 ID 不能为空") String projectId,
    @NotBlank(message = "团队名称不能为空") @Size(max = 64, message = "团队名称长度不能超过 64") String name,
    @Size(max = 2000, message = "团队描述长度不能超过 2000") String description,
    @Size(max = 256, message = "团队图标长度不能超过 256") String icon,
    String collabDefinitionId,
    @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String clientKey) {}
