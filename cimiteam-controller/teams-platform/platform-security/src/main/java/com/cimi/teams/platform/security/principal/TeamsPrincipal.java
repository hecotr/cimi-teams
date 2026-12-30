package com.cimi.teams.platform.security.principal;

import com.cimi.teams.platform.core.context.ActorType;
import java.util.Set;

/**
 * 不可变认证主体对象，统一承载真人用户、Agent 执行成员或系统服务身份信息。
 *
 * @param userId 主体唯一标识（真人用户 ID / Agent 成员 ID / 服务 ID）
 * @param username 登录名或服务名
 * @param displayName 展示名称
 * @param actorType 执行主体类型，默认 {@link ActorType#HUMAN}
 * @param roles 平台角色集合（不可变副本）
 */
public record TeamsPrincipal(
    String userId, String username, String displayName, ActorType actorType, Set<String> roles) {

  /** 超级管理员平台角色常量。 */
  public static final String ROLE_SUPER_ADMIN = "SUPER_ADMIN";

  /** 紧凑构造器：校验 {@code userId} 非空并对角色集合做不可变防御性拷贝。 */
  public TeamsPrincipal {
    if (userId == null || userId.isBlank()) {
      throw new IllegalArgumentException("userId must not be blank");
    }
    if (actorType == null) {
      actorType = ActorType.HUMAN;
    }
    roles = roles == null ? Set.of() : Set.copyOf(roles);
  }

  /**
   * 判断主体是否拥有指定平台角色。
   *
   * @param role 角色编码（如 {@code ADMIN}、{@code USER}）
   * @return 拥有该角色时返回 {@code true}
   */
  public boolean hasRole(String role) {
    return role != null && roles.contains(role);
  }

  /**
   * 判断主体是否为真人用户。
   *
   * @return {@code true} 表示真人用户
   */
  public boolean isHuman() {
    return actorType == ActorType.HUMAN;
  }

  /**
   * 判断主体是否为 Agent 执行成员。
   *
   * @return {@code true} 表示 Agent
   */
  public boolean isAgent() {
    return actorType == ActorType.AGENT;
  }

  /**
   * 判断主体是否为系统服务。
   *
   * @return {@code true} 表示系统主体
   */
  public boolean isSystem() {
    return actorType == ActorType.SYSTEM;
  }
}
