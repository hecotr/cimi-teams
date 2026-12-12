package com.cimi.teams.mailbox.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 批量领取待办结果 DTO（对应 gRPC {@code ClaimBatchResponse}）。
 *
 * <p>当无可领待办时 {@code items} 为空且 {@code activationId} 为 {@code null}，不递增 {@code fencingToken}、不占租约、不建
 * Activation（R16）。
 *
 * @param activationId 本次创建的 Activation ID（空批次时为 {@code null}）
 * @param requestId 稳定请求 ID（用于执行提供方去重与追踪，R20）
 * @param fencingToken 本次签发的 fencing token（空批次时为 0）
 * @param leaseExpiresAt 租约过期时间（空批次时为 {@code null}）
 * @param items 领取到的待办列表
 * @param memberSessionId 成员会话 ID
 * @param teamSessionId 协作会话 ID
 * @param teamMemberId 团队成员 ID
 * @param memberDisplayName 成员显示名
 * @param providerCode 执行提供方编码
 * @param providerSessionId 执行提供方会话 ID（可为空）
 * @param agentDefinitionId Agent 定义 ID
 * @param agentVersionNo Agent 定义版本号
 * @param model 模型标识
 * @param instructions Agent 指令
 * @param workspaceRootPath Workspace 根路径
 * @param draftId 本次执行的流式草稿 ID（R6）
 * @param attempt 尝试序号（从 1 递增）
 */
public record ClaimBatchResultDto(
    String activationId,
    String requestId,
    long fencingToken,
    LocalDateTime leaseExpiresAt,
    List<MailboxItemDto> items,
    String memberSessionId,
    String teamSessionId,
    String teamMemberId,
    String memberDisplayName,
    String providerCode,
    String providerSessionId,
    String agentDefinitionId,
    int agentVersionNo,
    String model,
    String instructions,
    String workspaceRootPath,
    String draftId,
    int attempt) {

  /**
   * 构造空批次领取结果（R16：不占租约、不递增 token、不建 Activation）。
   *
   * @param memberSessionId 成员会话 ID
   * @return 空批次结果
   */
  public static ClaimBatchResultDto empty(String memberSessionId) {
    return new ClaimBatchResultDto(
        null,
        null,
        0L,
        null,
        List.of(),
        memberSessionId,
        null,
        null,
        null,
        null,
        null,
        null,
        0,
        null,
        null,
        null,
        null,
        0);
  }

  /**
   * 判断本次领取结果是否为空批次。
   *
   * @return 无待办时返回 {@code true}
   */
  public boolean isEmpty() {
    return items == null || items.isEmpty() || activationId == null;
  }
}
