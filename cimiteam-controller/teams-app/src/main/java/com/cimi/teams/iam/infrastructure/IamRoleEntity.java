package com.cimi.teams.iam.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 平台角色持久化实体，映射 {@code iam_role} 表。 */
@TableName("iam_role")
public class IamRoleEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 角色编码（如 {@code SUPER_ADMIN} / {@code PLATFORM_ADMIN} / {@code USER}）。 */
  private String code;

  /** 角色名称。 */
  private String name;

  /** 角色描述。 */
  private String description;

  /** 是否内置角色（内置角色不可删除）。 */
  private Boolean builtin;

  public String getCode() {
    return code;
  }

  public void setCode(String code) {
    this.code = code;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public Boolean getBuiltin() {
    return builtin;
  }

  public void setBuiltin(Boolean builtin) {
    this.builtin = builtin;
  }
}
