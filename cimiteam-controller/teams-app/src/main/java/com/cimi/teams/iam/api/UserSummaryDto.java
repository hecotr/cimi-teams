package com.cimi.teams.iam.api;

/**
 * 用户摘要数据传输对象（对外契约）。
 *
 * <p>对齐 {@code phase1-api.md §1 UserBrief}，同时补充邮箱与手机号供跨模块展示使用。
 *
 * @param id 用户 ID（32 位无横线 UUID）
 * @param username 登录名/工号
 * @param displayName 姓名
 * @param email 邮箱
 * @param mobile 手机号
 * @param avatarUrl 头像地址
 * @param department 部门名称
 * @param status 用户状态（{@code ACTIVE} / {@code DISABLED}）
 */
public record UserSummaryDto(
    String id,
    String username,
    String displayName,
    String email,
    String mobile,
    String avatarUrl,
    String department,
    String status) {}
