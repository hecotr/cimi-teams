package com.cimi.teams.task.adapter;

import jakarta.validation.constraints.NotBlank;

/**
 * 变更验收人请求体（{@code POST /api/v1/tasks/{id}:changeAcceptor}）。
 *
 * @param acceptorMemberId 新验收人成员 ID
 * @param expectedVersion 乐观锁期望版本
 */
public record ChangeAcceptorRequest(
    @NotBlank(message = "acceptorMemberId 不能为空") String acceptorMemberId,
    Integer expectedVersion) {}
