package com.cimi.teams.im.api;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 消息 DTO（对外公开契约）。
 *
 * @param id 消息 ID
 * @param conversationId 会话 ID
 * @param seq 会话内递增序号
 * @param senderMemberId 发送者团队成员 ID（系统消息为空）
 * @param senderType 发送者类型（{@code HUMAN} / {@code AGENT} / {@code SYSTEM} / {@code ASSISTANT}）
 * @param type 消息类型
 * @param interactionMode 交互意图（{@code NORMAL} / {@code ASIDE} / {@code FAST_ASK}）
 * @param visibilityScope 可见范围（{@code CONVERSATION} / {@code DIRECTED} / {@code EPHEMERAL}）
 * @param agentReadable 写入时捕获的会话 {@code agents_can_read} 快照（R10）
 * @param content 结构化内容体
 * @param contentText 纯文本内容
 * @param replyToMessageId 回复引用的消息 ID
 * @param contextRefs 显式上下文引用
 * @param causationType 因果来源类型
 * @param causationId 因果来源 ID
 * @param chainDepth 触发链深度
 * @param activationId 所属 Activation ID
 * @param draftId 流式草稿 ID（R6）
 * @param attempt 流式生成尝试序号（R6）
 * @param interrupted 是否因中断产生的部分输出
 * @param status 状态（{@code NORMAL} / {@code RECALLED}）
 * @param recalledAt 撤回时间
 * @param recalledBy 撤回操作人
 * @param mentions 结构化 @ 提及列表
 * @param createTime 创建时间
 */
public record MessageDto(
    String id,
    String conversationId,
    long seq,
    String senderMemberId,
    String senderType,
    String type,
    String interactionMode,
    String visibilityScope,
    boolean agentReadable,
    Map<String, Object> content,
    String contentText,
    String replyToMessageId,
    Map<String, Object> contextRefs,
    String causationType,
    String causationId,
    int chainDepth,
    String activationId,
    String draftId,
    Integer attempt,
    boolean interrupted,
    String status,
    LocalDateTime recalledAt,
    String recalledBy,
    List<MessageMentionDto> mentions,
    LocalDateTime createTime) {}
