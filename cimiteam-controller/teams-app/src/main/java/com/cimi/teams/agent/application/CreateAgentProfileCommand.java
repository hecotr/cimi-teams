package com.cimi.teams.agent.application;

/**
 * 新建 Agent 定义命令（同步生成版本 1）。
 *
 * @param name Agent 名称
 * @param description 能力描述
 * @param avatarUrl 头像 URL
 * @param providerCode 执行提供方编码（如 {@code OPENCODE_ACP}）
 * @param model 模型标识
 * @param instructions 角色指令
 * @param toolPolicyJson 工具权限策略 JSON（为空时默认全部 {@code ask}）
 * @param extraMcpServersJson 额外 MCP 服务白名单 JSON
 * @param limitsJson 限额配置 JSON
 * @param autoPostOutput Turn 结束后是否自动发布正式消息（为空时默认 {@code true}）
 */
public record CreateAgentProfileCommand(
    String name,
    String description,
    String avatarUrl,
    String providerCode,
    String model,
    String instructions,
    String toolPolicyJson,
    String extraMcpServersJson,
    String limitsJson,
    Boolean autoPostOutput) {}
