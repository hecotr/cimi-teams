package com.cimi.teams.mailbox.api;

import java.time.LocalDateTime;

/**
 * Activation 投影摘要 DTO（对应 {@code mb_activation}）。
 *
 * @param id Activation ID
 * @param requestId 稳定请求 ID
 * @param memberSessionId 成员会话 ID
 * @param teamMemberId 团队成员 ID
 * @param teamSessionId 协作会话 ID
 * @param teamId 所属团队 ID
 * @param taskId 关联任务 ID
 * @param providerCode 执行提供方编码
 * @param providerSessionId 执行提供方会话 ID
 * @param fencingToken 领取时 fencing token
 * @param workerId 执行 Worker ID
 * @param status 当前状态
 * @param chainDepth 链路深度（R25）
 * @param draftId 流式草稿 ID（R6）
 * @param attempt 尝试序号
 * @param stopReason 停止原因
 * @param yieldKind 合作式让出类型
 * @param retryable 失败是否可重试
 * @param errorCode 错误码
 * @param errorMessage 错误详情
 * @param finalMessageId 落库正式消息 ID
 * @param inputTokens 输入 Token 数
 * @param outputTokens 输出 Token 数
 * @param activeExecMs 活跃执行时长（毫秒）
 * @param waitDurationMs 等待时长（毫秒）
 * @param claimedAt 领取时间
 * @param startedAt 开始时间
 * @param endedAt 结束时间
 * @param statusSeq 状态上报序号
 */
public record ActivationDto(
    String id,
    String requestId,
    String memberSessionId,
    String teamMemberId,
    String teamSessionId,
    String teamId,
    String taskId,
    String providerCode,
    String providerSessionId,
    long fencingToken,
    String workerId,
    String status,
    int chainDepth,
    String draftId,
    int attempt,
    String stopReason,
    String yieldKind,
    Boolean retryable,
    String errorCode,
    String errorMessage,
    String finalMessageId,
    Long inputTokens,
    Long outputTokens,
    Long activeExecMs,
    long waitDurationMs,
    LocalDateTime claimedAt,
    LocalDateTime startedAt,
    LocalDateTime endedAt,
    int statusSeq) {}
