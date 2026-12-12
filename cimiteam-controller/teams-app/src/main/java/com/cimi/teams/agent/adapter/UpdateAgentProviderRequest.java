package com.cimi.teams.agent.adapter;

/**
 * 更新执行提供方状态与配置请求体（{@code PATCH /api/v1/agent-providers/{code}}）。
 *
 * @param status 新状态（{@code ACTIVE} / {@code DISABLED}，可选）
 * @param configJson 提供方配置 JSON 字符串（可选）
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record UpdateAgentProviderRequest(
    String status, String configJson, Integer expectedVersion) {}
