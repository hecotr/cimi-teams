package com.cimi.teams.task.adapter;

import jakarta.validation.constraints.NotBlank;

/**
 * 添加任务前置依赖请求体（{@code POST /api/v1/tasks/{id}/dependencies}）。
 *
 * @param upstreamTaskId 前置任务 ID
 */
public record AddDependencyRequest(
    @NotBlank(message = "upstreamTaskId 不能为空") String upstreamTaskId) {}
