package com.cimi.teams.agent.api;

import java.time.LocalDateTime;

/**
 * Agent 定义历史版本 DTO。
 *
 * @param id 版本记录 ID
 * @param definitionId 所属 Agent 定义 ID
 * @param versionNo 版本号（从 1 递增，不可修改）
 * @param model 模型标识
 * @param instructions 角色指令
 * @param toolPolicyJson 工具权限策略 JSON
 * @param extraMcpServersJson 额外 MCP 服务白名单 JSON
 * @param limitsJson 限额配置 JSON
 * @param autoPostOutput Turn 结束后是否自动发布正式消息
 * @param changeNote 版本变更说明
 * @param createTime 创建时间（北京时间）
 */
public record AgentVersionDto(
    String id,
    String definitionId,
    int versionNo,
    String model,
    String instructions,
    String toolPolicyJson,
    String extraMcpServersJson,
    String limitsJson,
    boolean autoPostOutput,
    String changeNote,
    LocalDateTime createTime) {}
