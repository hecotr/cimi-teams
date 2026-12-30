package com.cimi.teams.agent.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 发布 Agent 新配置版本请求体（{@code POST /api/v1/agents/{id}/versions}）。
 *
 * @param model 模型标识
 * @param instructions 角色指令
 * @param toolPolicyJson 工具权限策略 JSON 字符串
 * @param extraMcpServersJson 额外 MCP 服务白名单 JSON 字符串
 * @param limitsJson 限额配置 JSON 字符串
 * @param autoPostOutput 是否自动发布正式消息
 * @param changeNote 版本变更说明
 * @param expectedVersion 期望乐观锁版本号（可选）
 */
public record CreateAgentVersionRequest(
    @NotBlank(message = "模型标识不能为空") @Size(max = 128, message = "模型标识不能超过 128 字符") String model,
    @NotBlank(message = "角色指令不能为空") String instructions,
    String toolPolicyJson,
    String extraMcpServersJson,
    String limitsJson,
    Boolean autoPostOutput,
    @Size(max = 256, message = "变更说明不能超过 256 字符") String changeNote,
    Integer expectedVersion) {}
