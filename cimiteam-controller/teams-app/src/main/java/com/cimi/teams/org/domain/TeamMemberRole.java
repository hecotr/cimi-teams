package com.cimi.teams.org.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 团队成员角色枚举（对齐 {@code phase1-db-schema.md §4.2}）。
 *
 * <p>Agent 成员固定为 {@link #MEMBER}；真人成员可为 {@link #OWNER}、{@link #ADMIN}、{@link #MEMBER} 或 {@link
 * #OBSERVER}。
 */
public enum TeamMemberRole {

  /** 团队所有者：拥有最高管理权（含归档、删除、移除其他 OWNER）。 */
  OWNER,

  /** 团队管理员：可编辑团队信息、管理成员、发布配置版本、停用/启用团队。 */
  ADMIN,

  /** 团队普通成员：可参与讨论与任务协作。 */
  MEMBER,

  /** 观察者：仅可只读查看团队与执行详情。 */
  OBSERVER;

  /**
   * 解析团队成员角色编码（忽略大小写）。
   *
   * @param code 角色编码
   * @return 角色枚举
   * @throws BizException 编码为空或非法时抛出 {@code COMMON_4000}
   */
  public static TeamMemberRole fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "团队成员角色不能为空");
    }
    try {
      return TeamMemberRole.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的团队成员角色: " + code);
    }
  }

  /**
   * 是否具备团队管理权限（{@link #OWNER} 或 {@link #ADMIN}）。
   *
   * @return 有管理权限返回 {@code true}
   */
  public boolean canManageTeam() {
    return this == OWNER || this == ADMIN;
  }

  /**
   * 是否为团队所有者。
   *
   * @return 所有者返回 {@code true}
   */
  public boolean isOwner() {
    return this == OWNER;
  }

  /**
   * 是否允许在团队会话中发言。
   *
   * @return 非 {@link #OBSERVER} 返回 {@code true}
   */
  public boolean canSpeak() {
    return this != OBSERVER;
  }
}
