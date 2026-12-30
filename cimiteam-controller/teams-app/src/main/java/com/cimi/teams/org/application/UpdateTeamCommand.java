package com.cimi.teams.org.application;

/**
 * 更新团队基本信息命令（TM-002）。
 *
 * @param name 新名称（非空时更新）
 * @param description 新描述（非空时更新）
 * @param icon 新图标（非空时更新）
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record UpdateTeamCommand(
    String name, String description, String icon, Integer expectedVersion) {}
