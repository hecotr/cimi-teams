package com.cimi.teams.org.adapter;

import jakarta.validation.constraints.Size;

/**
 * 暂停或恢复 Agent 成员请求体。
 *
 * @param reason 操作原因（可选）
 */
public record PauseMemberRequest(@Size(max = 256, message = "操作原因长度不能超过 256") String reason) {}
