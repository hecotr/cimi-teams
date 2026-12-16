package com.cimi.teams.im.api;

import java.util.List;

/**
 * 关联消息与任务命令（R12，支持 {@code SOURCE} / {@code RELATED} / {@code CARD}）。
 *
 * @param messageId 消息 ID
 * @param conversationId 会话 ID
 * @param taskId 任务 ID
 * @param linkType 关联类型（{@code SOURCE} / {@code RELATED} / {@code CARD}）
 * @param fileIds 随消息关联的文件 ID 列表
 */
public record LinkMessageToTaskCommand(
    String messageId,
    String conversationId,
    String taskId,
    String linkType,
    List<String> fileIds) {}
