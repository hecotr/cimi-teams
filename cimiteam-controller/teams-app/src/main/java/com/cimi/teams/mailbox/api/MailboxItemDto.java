package com.cimi.teams.mailbox.api;

import java.time.LocalDateTime;

/**
 * Agent 待办条目 DTO（对应 {@code mb_mailbox_item}）。
 *
 * @param id 待办 ID
 * @param memberSessionId 成员会话 ID
 * @param teamMemberId 团队成员 ID
 * @param teamSessionId 协作会话 ID
 * @param triggerType 触发类型
 * @param triggerRefType 触发引用类型
 * @param triggerRefId 触发引用 ID
 * @param taskId 关联任务 ID
 * @param priority 优先级
 * @param dedupKey 去重键
 * @param mergeable 是否可合并
 * @param causationId 因果 ID
 * @param chainDepth 链路深度（R25）
 * @param status 状态（{@code READY} / {@code CLAIMED} / {@code DONE} / {@code SKIPPED} / {@code
 *     CANCELLED} / {@code FAILED}）
 * @param activationId 关联 Activation ID
 * @param attempt 尝试次数
 * @param availableAt 可领取时间
 * @param resultNote 结果说明
 * @param createTime 创建时间
 */
public record MailboxItemDto(
    String id,
    String memberSessionId,
    String teamMemberId,
    String teamSessionId,
    String triggerType,
    String triggerRefType,
    String triggerRefId,
    String taskId,
    int priority,
    String dedupKey,
    boolean mergeable,
    String causationId,
    int chainDepth,
    String status,
    String activationId,
    int attempt,
    LocalDateTime availableAt,
    String resultNote,
    LocalDateTime createTime) {}
