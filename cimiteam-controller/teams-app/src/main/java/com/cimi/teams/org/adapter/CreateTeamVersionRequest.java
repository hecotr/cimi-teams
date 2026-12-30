package com.cimi.teams.org.adapter;

import jakarta.validation.constraints.Size;

/**
 * 确认并发布团队新版本请求体（{@code POST /api/v1/teams/{id}/versions}）。
 *
 * @param remark 版本说明（可选）
 * @param expectedVersion 期望团队乐观锁版本号（可选）
 */
public record CreateTeamVersionRequest(
    @Size(max = 256, message = "版本说明长度不能超过 256") String remark, Integer expectedVersion) {}
