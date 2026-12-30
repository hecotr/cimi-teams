package com.cimi.teams.im.api;

import java.util.List;
import java.util.Map;

/**
 * 发送消息命令（供 REST 接口与 Agent/MCP 通过 {@link ImFacade} 调用）。
 *
 * @param conversationId 目标会话 ID
 * @param clientMsgId 客户端生成的幂等键（为空时对 Agent 按 R3 规则生成）
 * @param senderMemberId 发送者团队成员 ID
 * @param senderType 发送者类型（{@code HUMAN} / {@code AGENT} / {@code ASSISTANT}）
 * @param type 消息类型（{@code TEXT} / {@code MARKDOWN} / {@code FILE} / {@code IMAGE} / {@code
 *     AGENT_OUTPUT}）
 * @param interactionMode 交互意图（默认 {@code NORMAL}）
 * @param content 结构化内容体
 * @param contentText 纯文本内容（为空时自动从 {@code content} 提取）
 * @param mentions 结构化 @ 提及列表
 * @param replyToMessageId 回复引用的消息 ID
 * @param contextRefs 显式上下文引用
 * @param causationType 因果来源类型
 * @param causationId 因果来源 ID
 * @param chainDepth 触发链深度（人发为 0，Agent 逐级 +1）
 * @param activationId 所属 Activation ID
 * @param draftId 流式草稿 ID（R6）
 * @param attempt 流式生成尝试序号（R6）
 * @param interrupted 是否为中断落库的部分输出
 */
public record SendMessageCommand(
    String conversationId,
    String clientMsgId,
    String senderMemberId,
    String senderType,
    String type,
    String interactionMode,
    Map<String, Object> content,
    String contentText,
    List<MentionInput> mentions,
    String replyToMessageId,
    Map<String, Object> contextRefs,
    String causationType,
    String causationId,
    int chainDepth,
    String activationId,
    String draftId,
    Integer attempt,
    boolean interrupted) {}
