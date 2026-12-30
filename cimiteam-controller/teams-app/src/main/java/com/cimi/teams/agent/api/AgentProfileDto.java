package com.cimi.teams.agent.api;

import java.time.LocalDateTime;

/**
 * Agent 定义与当前版本配置 DTO（对外可见契约）。
 *
 * @param id Agent 定义 ID
 * @param name Agent 名称
 * @param description 能力描述
 * @param avatarUrl 头像地址
 * @param providerCode 执行提供方编码（如 {@code OPENCODE_ACP}）
 * @param status 状态（{@code ACTIVE} / {@code DISABLED}）
 * @param currentVersionNo 当前生效版本号
 * @param version 乐观锁版本号
 * @param model 当前版本使用的模型标识
 * @param instructions 当前版本的角色指令
 * @param toolPolicyJson 当前版本的工具权限策略 JSON
 * @param extraMcpServersJson 额外允许挂载的 MCP 服务列表 JSON
 * @param limitsJson 执行限额配置 JSON
 * @param autoPostOutput Turn 结束后是否自动将最终输出写成正式消息
 * @param createTime 创建时间（北京时间）
 * @param updateTime 最后修改时间（北京时间）
 */
public record AgentProfileDto(
    String id,
    String name,
    String description,
    String avatarUrl,
    String providerCode,
    String status,
    int currentVersionNo,
    int version,
    String model,
    String instructions,
    String toolPolicyJson,
    String extraMcpServersJson,
    String limitsJson,
    boolean autoPostOutput,
    LocalDateTime createTime,
    LocalDateTime updateTime,
    Scope scope) {
  public record Scope(String projectId, String clientKey, String privateUserId) {
    public boolean visibleTo(String project, String user) {
      return projectId.equals(project) && (privateUserId == null || privateUserId.equals(user));
    }
  }

  public AgentProfileDto(
      String id,
      String name,
      String description,
      String avatarUrl,
      String providerCode,
      String status,
      int currentVersionNo,
      int version,
      String model,
      String instructions,
      String toolPolicyJson,
      String extraMcpServersJson,
      String limitsJson,
      boolean autoPostOutput,
      LocalDateTime createTime,
      LocalDateTime updateTime) {
    this(
        id,
        name,
        description,
        avatarUrl,
        providerCode,
        status,
        currentVersionNo,
        version,
        model,
        instructions,
        toolPolicyJson,
        extraMcpServersJson,
        limitsJson,
        autoPostOutput,
        createTime,
        updateTime,
        null);
  }
}
