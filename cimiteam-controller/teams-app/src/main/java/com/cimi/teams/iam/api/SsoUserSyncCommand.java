package com.cimi.teams.iam.api;

/**
 * 企业 SSO / IAM 用户同步命令（ACC-001、ACC-003）。
 *
 * @param ssoSubject SSO 中的用户唯一标识（必填）
 * @param username 登录名/工号（必填）
 * @param displayName 姓名（必填）
 * @param email 邮箱
 * @param mobile 手机号
 * @param avatarUrl 头像地址
 * @param department 部门名称
 * @param active 是否在职活跃；为 {@code false} 时触发用户停用联动
 */
public record SsoUserSyncCommand(
    String ssoSubject,
    String username,
    String displayName,
    String email,
    String mobile,
    String avatarUrl,
    String department,
    boolean active) {}
