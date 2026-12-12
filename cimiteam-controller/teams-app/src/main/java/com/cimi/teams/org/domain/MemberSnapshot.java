package com.cimi.teams.org.domain;

/**
 * 供纯领域规则校验使用的团队成员轻量快照。
 *
 * @param memberId 成员 ID
 * @param memberType 成员类型
 * @param userId 真人用户 ID
 * @param agentDefinitionId Agent 定义 ID
 * @param displayName 团队内显示名
 * @param teamRole 团队角色
 * @param leader 是否为 Leader
 * @param responsibility 职责说明
 * @param status 成员状态
 */
public record MemberSnapshot(
    String memberId,
    TeamMemberType memberType,
    String userId,
    String agentDefinitionId,
    String displayName,
    TeamMemberRole teamRole,
    boolean leader,
    String responsibility,
    TeamMemberStatus status) {}
