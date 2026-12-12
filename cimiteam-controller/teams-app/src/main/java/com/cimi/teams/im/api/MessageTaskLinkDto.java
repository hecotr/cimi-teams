package com.cimi.teams.im.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 消息与任务关联记录 DTO（R12）。
 *
 * @param id 关联记录 ID
 * @param messageId 消息 ID
 * @param conversationId 会话 ID
 * @param taskId 任务 ID
 * @param linkType 关联类型（{@code SOURCE} / {@code RELATED} / {@code CARD}）
 * @param fileIds 随消息关联的文件 ID 列表
 * @param createTime 创建时间
 */
public record MessageTaskLinkDto(
    String id,
    String messageId,
    String conversationId,
    String taskId,
    String linkType,
    List<String> fileIds,
    LocalDateTime createTime) {}
