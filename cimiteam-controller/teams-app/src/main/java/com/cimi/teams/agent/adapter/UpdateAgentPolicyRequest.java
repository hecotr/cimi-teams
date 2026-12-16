package com.cimi.teams.agent.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 更新 Agent 工具权限策略请求体（{@code PATCH /api/v1/agents/{id}/policy}）。
 *
 * @param toolPolicyJson 工具权限策略 JSON 字符串
 * @param changeNote 变更说明（可选）
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record UpdateAgentPolicyRequest(
    @NotBlank(message = "工具权限策略 JSON 不能为空") String toolPolicyJson,
    @Size(max = 256, message = "变更说明不能超过 256 字符") String changeNote,
    Integer expectedVersion) {}
