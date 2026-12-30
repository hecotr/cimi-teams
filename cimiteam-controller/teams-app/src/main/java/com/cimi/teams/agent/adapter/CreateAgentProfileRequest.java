package com.cimi.teams.agent.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建 Agent 定义请求体（{@code POST /api/v1/agents} / {@code /api/v1/agent-definitions}）。
 *
 * @param name Agent 名称
 * @param description 能力描述
 * @param avatarUrl 头像地址
 * @param providerCode 执行提供方编码（如 {@code OPENCODE_ACP}）
 * @param model 模型标识
 * @param instructions 角色指令
 * @param toolPolicyJson 工具权限策略 JSON 字符串
 * @param extraMcpServersJson 额外 MCP 服务白名单 JSON 字符串
 * @param limitsJson 限额配置 JSON 字符串
 * @param autoPostOutput Turn 结束后是否自动发布正式消息
 */
public record CreateAgentProfileRequest(
    @NotBlank(message = "Agent 名称不能为空") @Size(max = 64, message = "Agent 名称不能超过 64 字符") String name,
    String description,
    @Size(max = 512, message = "头像地址不能超过 512 字符") String avatarUrl,
    @NotBlank(message = "执行提供方编码不能为空") String providerCode,
    @NotBlank(message = "模型标识不能为空") @Size(max = 128, message = "模型标识不能超过 128 字符") String model,
    @NotBlank(message = "角色指令不能为空") String instructions,
    String toolPolicyJson,
    String extraMcpServersJson,
    String limitsJson,
    Boolean autoPostOutput,
    @Size(max = 64) String projectId,
    @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String clientKey,
    Boolean personal) {}
