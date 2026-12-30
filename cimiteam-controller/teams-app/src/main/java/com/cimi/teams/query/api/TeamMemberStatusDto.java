package com.cimi.teams.query.api;

import java.util.List;

/**
 * 团队工作台成员状态面板条目 DTO（TW-004）。
 *
 * @param memberId 团队成员 ID
 * @param displayName 团队内显示名
 * @param memberType 成员类型（{@code HUMAN} / {@code AGENT}）
 * @param teamRole 团队角色
 * @param leader 是否为团队 Leader
 * @param status 成员状态（{@code ACTIVE} / {@code PAUSED}）
 * @param activeTaskCount 当前负责的未完成任务数
 * @param activeTaskIds 当前负责的未完成任务 ID 列表
 */
public record TeamMemberStatusDto(
    String memberId,
    String displayName,
    String memberType,
    String teamRole,
    boolean leader,
    String status,
    int activeTaskCount,
    List<String> activeTaskIds) {}
