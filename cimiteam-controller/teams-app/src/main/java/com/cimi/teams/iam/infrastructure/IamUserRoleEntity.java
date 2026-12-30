package com.cimi.teams.iam.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 用户平台角色关联持久化实体，映射 {@code iam_user_role} 表。 */
@TableName("iam_user_role")
public class IamUserRoleEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 用户 ID。 */
  private String userId;

  /** 角色编码。 */
  private String roleCode;

  /** 授权人用户 ID。 */
  private String grantedBy;

  public String getUserId() {
    return userId;
  }

  public void setUserId(String userId) {
    this.userId = userId;
  }

  public String getRoleCode() {
    return roleCode;
  }

  public void setRoleCode(String roleCode) {
    this.roleCode = roleCode;
  }

  public String getGrantedBy() {
    return grantedBy;
  }

  public void setGrantedBy(String grantedBy) {
    this.grantedBy = grantedBy;
  }
}
