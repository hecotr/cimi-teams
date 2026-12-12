package com.cimi.teams.task.adapter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 选定消息创建任务请求体（{@code POST /api/v1/messages:toTask}，R12 必须携带 {@code Idempotency-Key} 请求头）。
 *
 * @param conversationId 源会话 ID
 * @param messageIds 选定的源消息 ID 列表
 * @param fileIds 随消息带入的文件 ID 列表
 * @param task 主任务创建参数
 */
public record MessageToTaskRequest(
    @NotBlank(message = "conversationId 不能为空") String conversationId,
    @NotEmpty(message = "messageIds 不能为空") List<String> messageIds,
    List<String> fileIds,
    @NotNull(message = "task 参数不能为空") @Valid CreateTaskRequest task) {}
