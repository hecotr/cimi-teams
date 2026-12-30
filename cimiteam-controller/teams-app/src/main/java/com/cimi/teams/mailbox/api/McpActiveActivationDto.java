package com.cimi.teams.mailbox.api;

/**
 * 经 R24 凭证与租约持有者双重校验后解析出的当前在途 Activation 上下文 DTO（供 MCP Tools 使用）。
 *
 * @param activationId 当前在途 Activation ID
 * @param memberSessionId 成员会话 ID
 * @param teamSessionId 协作会话 ID
 * @param teamId 所属团队 ID
 * @param teamMemberId 调用者 Agent 成员 ID
 * @param workerId 租约持有者 Worker ID
 * @param conversationId 默认关联的 IM 会话 ID
 * @param taskId 默认关联的任务 ID（可为空）
 * @param chainDepth 当前 Activation 的链路深度（R25，后续 MCP 动作使用 {@code chainDepth + 1}）
 */
public record McpActiveActivationDto(
    String activationId,
    String memberSessionId,
    String teamSessionId,
    String teamId,
    String teamMemberId,
    String workerId,
    String conversationId,
    String taskId,
    int chainDepth,
    String participationMode) {
  public McpActiveActivationDto(
      String activationId,
      String memberSessionId,
      String teamSessionId,
      String teamId,
      String teamMemberId,
      String workerId,
      String conversationId,
      String taskId,
      int chainDepth) {
    this(
        activationId,
        memberSessionId,
        teamSessionId,
        teamId,
        teamMemberId,
        workerId,
        conversationId,
        taskId,
        chainDepth,
        "COLLABORATE");
  }
}
