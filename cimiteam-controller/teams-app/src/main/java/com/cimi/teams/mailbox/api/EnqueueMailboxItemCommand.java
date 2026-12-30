package com.cimi.teams.mailbox.api;

import java.time.LocalDateTime;

/**
 * 投递 Agent 待办命令（写入 {@code mb_mailbox_item} 并经 Outbox 通知 {@code mailbox.ready}）。
 *
 * @param memberSessionId 目标成员会话 ID
 * @param teamMemberId 目标 Agent 团队成员 ID
 * @param teamSessionId 所属协作会话 ID
 * @param teamId 所属团队 ID（用于 Outbox 事件载荷）
 * @param triggerType 触发类型（如 {@code MESSAGE_MENTION} / {@code TASK_ASSIGNED} / {@code
 *     APPROVAL_RESULT}）
 * @param triggerRefType 触发引用类型（{@code MESSAGE} / {@code TASK} / {@code TODO}）
 * @param triggerRefId 触发引用 ID
 * @param taskId 关联任务 ID（可选）
 * @param priority 优先级（0 最高；控制类 0、审批结果 1、普通 5）
 * @param dedupKey 去重键（全局唯一，如 {@code MSG:{messageId}:{memberId}}）
 * @param mergeable 是否可与同任务其他待办合并至同一 Turn
 * @param causationId 因果链路 ID（可选）
 * @param chainDepth 链路深度（真人触发 0，Agent 经 MCP 触发 +1，R25）
 * @param availableAt 可领取时间（为空时按优先级/防抖窗口自动计算）
 */
public record EnqueueMailboxItemCommand(
    String memberSessionId,
    String teamMemberId,
    String teamSessionId,
    String teamId,
    String triggerType,
    String triggerRefType,
    String triggerRefId,
    String taskId,
    int priority,
    String dedupKey,
    boolean mergeable,
    String causationId,
    int chainDepth,
    LocalDateTime availableAt) {}
