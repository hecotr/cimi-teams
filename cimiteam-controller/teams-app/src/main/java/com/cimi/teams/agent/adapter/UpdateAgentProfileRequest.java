package com.cimi.teams.agent.adapter;

import jakarta.validation.constraints.Size;

/**
 * 更新 Agent 定义基础信息请求体（{@code PATCH /api/v1/agents/{id}}）。
 *
 * @param name 新名称（可选）
 * @param description 新描述（可选）
 * @param avatarUrl 新头像地址（可选）
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record UpdateAgentProfileRequest(
    @Size(max = 64, message = "Agent 名称不能超过 64 字符") String name,
    String description,
    @Size(max = 512, message = "头像地址不能超过 512 字符") String avatarUrl,
    Integer expectedVersion) {}
