package com.cimi.teams.iam.adapter;

import jakarta.validation.constraints.Size;

/**
 * 停用用户请求体。
 *
 * @param reason 停用原因（可选，最长 256 字符）
 */
public record DisableUserRequest(@Size(max = 256, message = "停用原因长度不能超过 256 个字符") String reason) {}
