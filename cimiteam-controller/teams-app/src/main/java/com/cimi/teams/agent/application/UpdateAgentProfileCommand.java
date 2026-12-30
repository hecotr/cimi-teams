package com.cimi.teams.agent.application;

/**
 * 更新 Agent 定义基础元数据命令。
 *
 * @param name 新名称（可选）
 * @param description 新描述（可选）
 * @param avatarUrl 新头像地址（可选）
 * @param expectedVersion 期望的乐观锁版本号（可选）
 */
public record UpdateAgentProfileCommand(
    String name, String description, String avatarUrl, Integer expectedVersion) {}
