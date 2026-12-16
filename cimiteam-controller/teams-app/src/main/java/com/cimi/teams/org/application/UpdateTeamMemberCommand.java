package com.cimi.teams.org.application;

/**
 * 更新团队成员命令（TM-023 / TM-024）。
 *
 * @param displayName 新显示名（非空时更新）
 * @param teamRole 新团队角色（非空时更新）
 * @param responsibility 新职责说明（非空时更新）
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record UpdateTeamMemberCommand(
    String displayName, String teamRole, String responsibility, Integer expectedVersion) {}
