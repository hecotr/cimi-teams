package com.cimi.teams.task.adapter;

import jakarta.validation.constraints.NotBlank;

/**
 * 变更业务负责人请求体（{@code POST /api/v1/tasks/{id}:changeOwner}）。
 *
 * @param businessOwnerMemberId 新业务负责人成员 ID
 * @param expectedVersion 乐观锁期望版本
 */
public record ChangeOwnerRequest(
    @NotBlank(message = "businessOwnerMemberId 不能为空") String businessOwnerMemberId,
    Integer expectedVersion) {}
