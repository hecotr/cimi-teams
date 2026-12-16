package com.cimi.teams.definition.api;

/**
 * 协作定义与当前生效版本快照 DTO（CD-005、CD-008）。
 *
 * @param definitionId 协作定义 ID
 * @param versionId 协作定义版本 ID
 * @param versionNo 协作定义版本号
 * @param name 协作定义名称
 * @param description 协作定义描述
 * @param builtin 是否平台内置默认定义
 * @param status 定义状态（{@code ACTIVE} / {@code DISABLED}）
 * @param mode 协作模式（如 {@code LEADER_CENTRALIZED}）
 * @param instructions 自然语言协作说明
 * @param guardPolicy 防循环与频控 Guard 参数
 * @param routingPolicy 路由与响应策略参数
 */
public record CollabDefinitionDto(
    String definitionId,
    String versionId,
    int versionNo,
    String name,
    String description,
    boolean builtin,
    String status,
    String mode,
    String instructions,
    GuardPolicyDto guardPolicy,
    RoutingPolicyDto routingPolicy) {}
