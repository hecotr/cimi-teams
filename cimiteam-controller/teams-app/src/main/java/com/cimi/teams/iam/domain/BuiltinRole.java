package com.cimi.teams.iam.domain;

import java.util.Set;

/**
 * 一期内置平台角色编码常量。
 *
 * <p>对齐 {@code phase1-db-schema.md §2.2} 与 {@code V3__iam_tables.sql} 预置角色数据。
 */
public final class BuiltinRole {

  /** 超级管理员：全局配置、角色与权限点管理。 */
  public static final String SUPER_ADMIN = "SUPER_ADMIN";

  /** 平台管理员：用户、团队、Agent 定义、预算与系统管理。 */
  public static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";

  /** 管理员：用户、团队、Agent 定义、预算与审计管理。 */
  public static final String ADMIN = "ADMIN";

  /** 审计员：只读审计日志与运维观测权限。 */
  public static final String AUDITOR = "AUDITOR";

  /** 普通用户：未显式分配角色时的默认角色。 */
  public static final String USER = "USER";

  /** 具备用户停用等管理权限的内置角色集合。 */
  public static final Set<String> USER_MANAGE_ROLES = Set.of(SUPER_ADMIN, PLATFORM_ADMIN, ADMIN);

  private BuiltinRole() {}
}
