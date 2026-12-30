package com.cimi.teams.iam.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 角色权限点持久化实体，映射 {@code iam_role_permission} 表。 */
@TableName("iam_role_permission")
public class IamRolePermissionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 平台角色编码。 */
  private String roleCode;

  /** 权限点标识（如 {@code admin:user:manage}、{@code project:create}）。 */
  private String permission;

  public String getRoleCode() {
    return roleCode;
  }

  public void setRoleCode(String roleCode) {
    this.roleCode = roleCode;
  }

  public String getPermission() {
    return permission;
  }

  public void setPermission(String permission) {
    this.permission = permission;
  }
}
