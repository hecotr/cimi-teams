package com.cimi.teams.task.api;

import java.util.List;

/**
 * 选定消息创建任务命令（IM-035 / TK-002 / R12）。
 *
 * @param conversationId 源会话 ID
 * @param messageIds 选定的源消息 ID 列表
 * @param fileIds 随消息带入的文件 ID 列表（可选）
 * @param task 待创建主任务参数
 */
public record CreateTaskFromMessageCommand(
    String conversationId, List<String> messageIds, List<String> fileIds, CreateTaskCommand task) {}
