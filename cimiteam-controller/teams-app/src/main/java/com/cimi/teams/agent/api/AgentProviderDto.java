package com.cimi.teams.agent.api;

/**
 * 执行提供方 DTO（{@code agt_provider}，AG-062）。
 *
 * @param id 提供方记录 ID
 * @param code 提供方编码（{@code OPENCODE_ACP} / {@code CIMI_HARNESS}）
 * @param name 展示名称
 * @param status 状态（{@code ACTIVE} / {@code DISABLED}）
 * @param capabilitiesJson 能力声明 JSON
 * @param configJson 提供方级配置 JSON
 * @param version 乐观锁版本号
 */
public record AgentProviderDto(
    String id,
    String code,
    String name,
    String status,
    String capabilitiesJson,
    String configJson,
    int version) {}
