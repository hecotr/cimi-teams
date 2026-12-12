package com.cimi.teams.definition.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 协作定义持久化实体，映射 {@code def_collab_definition} 表（{@code phase1-db-schema.md §6.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段，额外声明 {@code @Version} 乐观锁字段。
 */
@TableName("def_collab_definition")
public class CollabDefinitionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 协作定义名称。 */
  @TableField("name")
  private String name;

  /** 协作定义描述。 */
  @TableField("description")
  private String description;

  /** 是否为平台内置默认定义（内置定义不可修改、不可删除）。 */
  @TableField("builtin")
  private Boolean builtin;

  /** 当前生效版本号。 */
  @TableField("current_version_no")
  private Integer currentVersionNo;

  /** 定义状态（{@code ACTIVE} / {@code DISABLED}）。 */
  @TableField("status")
  private String status;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  /**
   * 获取协作定义名称。
   *
   * @return 名称
   */
  public String getName() {
    return name;
  }

  /**
   * 设置协作定义名称。
   *
   * @param name 名称
   */
  public void setName(String name) {
    this.name = name;
  }

  /**
   * 获取协作定义描述。
   *
   * @return 描述
   */
  public String getDescription() {
    return description;
  }

  /**
   * 设置协作定义描述。
   *
   * @param description 描述
   */
  public void setDescription(String description) {
    this.description = description;
  }

  /**
   * 获取是否为内置定义标记。
   *
   * @return 是否内置
   */
  public Boolean getBuiltin() {
    return builtin;
  }

  /**
   * 设置是否为内置定义标记。
   *
   * @param builtin 是否内置
   */
  public void setBuiltin(Boolean builtin) {
    this.builtin = builtin;
  }

  /**
   * 获取当前生效版本号。
   *
   * @return 当前版本号
   */
  public Integer getCurrentVersionNo() {
    return currentVersionNo;
  }

  /**
   * 设置当前生效版本号。
   *
   * @param currentVersionNo 当前版本号
   */
  public void setCurrentVersionNo(Integer currentVersionNo) {
    this.currentVersionNo = currentVersionNo;
  }

  /**
   * 获取定义状态。
   *
   * @return 状态编码
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置定义状态。
   *
   * @param status 状态编码
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取乐观锁版本号。
   *
   * @return 版本号
   */
  public Integer getVersion() {
    return version;
  }

  /**
   * 设置乐观锁版本号。
   *
   * @param version 版本号
   */
  public void setVersion(Integer version) {
    this.version = version;
  }
}
