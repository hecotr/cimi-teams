package com.cimi.teams.org.application;

/**
 * 发布确认团队配置版本命令（TM-031）。
 *
 * @param remark 版本说明（可选）
 * @param expectedVersion 期望团队乐观锁版本号（可选）
 */
public record CreateTeamVersionCommand(String remark, Integer expectedVersion) {}
