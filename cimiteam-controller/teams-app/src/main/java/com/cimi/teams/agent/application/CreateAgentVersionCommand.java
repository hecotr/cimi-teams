package com.cimi.teams.agent.application;

/**
 * 为 Agent 定义发布新配置版本命令（AG-061）。
 *
 * @param model 模型标识
 * @param instructions 角色指令
 * @param toolPolicyJson 工具权限策略 JSON
 * @param extraMcpServersJson 额外 MCP 服务白名单 JSON
 * @param limitsJson 限额配置 JSON
 * @param autoPostOutput 是否自动发布正式消息
 * @param changeNote 版本变更说明
 * @param expectedVersion 期望的 Agent 定义乐观锁版本号（可选）
 */
public record CreateAgentVersionCommand(
    String model,
    String instructions,
    String toolPolicyJson,
    String extraMcpServersJson,
    String limitsJson,
    Boolean autoPostOutput,
    String changeNote,
    Integer expectedVersion) {}
