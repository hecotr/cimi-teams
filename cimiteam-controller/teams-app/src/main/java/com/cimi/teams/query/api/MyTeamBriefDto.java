package com.cimi.teams.query.api;

/**
 * 个人工作台团队摘要 DTO（PW-001 / PW-008）。
 *
 * @param teamId 团队 ID
 * @param projectId 所属项目 ID
 * @param name 团队名称
 * @param status 团队状态
 * @param defaultConversationId 默认群组会话 ID
 * @param memberCount 成员数量
 * @param myRole 当前用户在该团队中的角色（可空）
 */
public record MyTeamBriefDto(
    String teamId,
    String projectId,
    String name,
    String status,
    String defaultConversationId,
    long memberCount,
    String myRole) {}
