package com.cimi.teams.task.adapter;

import jakarta.validation.constraints.NotBlank;

/**
 * 分配执行者请求体（{@code POST /api/v1/tasks/{id}:assign}）。
 *
 * @param assigneeMemberId 目标执行者成员 ID
 * @param expectedVersion 乐观锁期望版本
 */
public record AssignTaskRequest(
    @NotBlank(message = "assigneeMemberId 不能为空") String assigneeMemberId,
    Integer expectedVersion) {}
