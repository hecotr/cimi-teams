package com.cimi.teams.project.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 项目成员角色枚举。
 *
 * <p>对应 {@code prj_project_member.role} 字段取值：{@code OWNER}、{@code ADMIN}、{@code MEMBER}、{@code
 * VIEWER}。
 */
public enum ProjectMemberRole {

  /** 项目所有者，拥有项目全部管理权限（含归档与成员角色修改）。 */
  OWNER,

  /** 项目管理员，可修改项目信息、增删普通成员及创建团队。 */
  ADMIN,

  /** 项目普通成员，拥有只读查看与被加入项目下团队的资格。 */
  MEMBER,

  VIEWER;

  /**
   * 判断当前角色是否为项目所有者。
   *
   * @return {@code true} 表示 {@link #OWNER}
   */
  public boolean isOwner() {
    return this == OWNER;
  }

  /**
   * 判断当前角色是否具有项目管理权限（{@link #OWNER} 或 {@link #ADMIN}）。
   *
   * @return 具有管理权限返回 {@code true}
   */
  public boolean canManageProject() {
    return this == OWNER || this == ADMIN;
  }

  /**
   * 根据字符串编码解析项目成员角色（大小写不敏感）。
   *
   * @param code 角色编码
   * @return 对应的 {@link ProjectMemberRole}
   * @throws BizException 当编码为空或非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static ProjectMemberRole fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "项目成员角色不能为空");
    }
    try {
      return ProjectMemberRole.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "无效的项目成员角色: " + code);
    }
  }
}
