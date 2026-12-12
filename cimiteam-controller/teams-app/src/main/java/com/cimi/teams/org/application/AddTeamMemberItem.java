package com.cimi.teams.org.application;

/**
 * 批量添加团队成员单项命令（TM-020 / TM-021）。
 *
 * @param type 成员类型（{@code HUMAN} / {@code AGENT}）
 * @param userId 真人用户 ID（{@code HUMAN} 必填）
 * @param agentDefinitionId Agent 定义 ID（{@code AGENT} 必填）
 * @param displayName 团队内显示名（真人可缺省，自动取 IAM 显示名；Agent 必填）
 * @param teamRole 团队角色（真人缺省 {@code MEMBER}；Agent 固定 {@code MEMBER}）
 * @param responsibility 职责说明（可选）
 */
public record AddTeamMemberItem(
    String type,
    String userId,
    String agentDefinitionId,
    String displayName,
    String teamRole,
    String responsibility) {}
