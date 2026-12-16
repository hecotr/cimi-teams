package com.cimi.teams.im.api;

import java.util.Map;

/**
 * 发送系统消息或结构化卡片消息命令（IM-024 / IM-025 / R12）。
 *
 * @param conversationId 目标会话 ID
 * @param type 消息类型（{@code SYSTEM} 或 {@code CARD}）
 * @param interactionMode 交互意图（系统消息默认 {@code ASIDE}，卡片消息默认 {@code NORMAL}）
 * @param content 结构化内容体
 * @param contentText 纯文本摘要
 * @param causationType 因果来源类型（如 {@code TASK} / {@code TODO} / {@code SYSTEM}）
 * @param causationId 因果来源 ID
 * @param linkedTaskId 若为任务卡片，同事务写入 {@code link_type=CARD} 关联的任务 ID（R12，可为空）
 */
public record SendSystemOrCardCommand(
    String conversationId,
    String type,
    String interactionMode,
    Map<String, Object> content,
    String contentText,
    String causationType,
    String causationId,
    String linkedTaskId) {}
