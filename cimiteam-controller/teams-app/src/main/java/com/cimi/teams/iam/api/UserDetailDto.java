package com.cimi.teams.iam.api;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 用户详情与当前登录用户资料 DTO（对外契约）。
 *
 * <p>对齐 {@code phase1-api.md §2 GET /me} 与 {@code GET /users/{id}}，时间字段携带北京时间偏移 {@code +08:00}。
 *
 * @param id 用户 ID
 * @param username 登录名/工号
 * @param displayName 姓名
 * @param email 邮箱
 * @param mobile 手机号
 * @param avatarUrl 头像地址
 * @param department 部门名称
 * @param status 状态（{@code ACTIVE} / {@code DISABLED}）
 * @param roles 平台角色编码列表（未显式分配角色时默认 {@code ["USER"]}）
 * @param permissions 平台权限点列表
 * @param lastLoginAt 最近登录时间（北京时间偏移）
 * @param disabledAt 停用时间（北京时间偏移，活跃用户为 {@code null}）
 */
public record UserDetailDto(
    String id,
    String username,
    String displayName,
    String email,
    String mobile,
    String avatarUrl,
    String department,
    String status,
    List<String> roles,
    List<String> permissions,
    OffsetDateTime lastLoginAt,
    OffsetDateTime disabledAt) {

  /** 紧凑构造器：确保集合不可变。 */
  public UserDetailDto {
    roles = roles == null ? List.of() : List.copyOf(roles);
    permissions = permissions == null ? List.of() : List.copyOf(permissions);
  }
}
