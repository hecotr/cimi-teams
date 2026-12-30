package com.cimi.teams.project.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 项目持久化实体，映射 {@code prj_project} 表（{@code phase1-db-schema.md §3.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段，额外声明 {@code @Version} 乐观锁字段。
 */
@TableName("prj_project")
public class ProjectEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 项目编码（唯一，便于二期与 Pack 项目映射）。 */
  @TableField("code")
  private String code;

  /** 项目名称。 */
  @TableField("name")
  private String name;

  /** 项目描述。 */
  @TableField("description")
  private String description;

  /** 项目负责人用户 ID。 */
  @TableField("owner_user_id")
  private String ownerUserId;

  /** 项目状态（{@code ACTIVE} / {@code ARCHIVED}）。 */
  @TableField("status")
  private String status;

  /** 归档时间（北京时间）。 */
  @TableField("archived_at")
  private LocalDateTime archivedAt;

  /** 外部系统引用（二期预留：Pack 项目 ID）。 */
  @TableField("external_ref")
  private String externalRef;

  @TableField("discoverable")
  private boolean discoverable;

  public boolean isDiscoverable() {
    return discoverable;
  }

  public void setDiscoverable(boolean discoverable) {
    this.discoverable = discoverable;
  }

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  /**
   * 获取项目编码。
   *
   * @return 项目编码
   */
  public String getCode() {
    return code;
  }

  /**
   * 设置项目编码。
   *
   * @param code 项目编码
   */
  public void setCode(String code) {
    this.code = code;
  }

  /**
   * 获取项目名称。
   *
   * @return 项目名称
   */
  public String getName() {
    return name;
  }

  /**
   * 设置项目名称。
   *
   * @param name 项目名称
   */
  public void setName(String name) {
    this.name = name;
  }

  /**
   * 获取项目描述。
   *
   * @return 项目描述
   */
  public String getDescription() {
    return description;
  }

  /**
   * 设置项目描述。
   *
   * @param description 项目描述
   */
  public void setDescription(String description) {
    this.description = description;
  }

  /**
   * 获取项目负责人用户 ID。
   *
   * @return 负责人用户 ID
   */
  public String getOwnerUserId() {
    return ownerUserId;
  }

  /**
   * 设置项目负责人用户 ID。
   *
   * @param ownerUserId 负责人用户 ID
   */
  public void setOwnerUserId(String ownerUserId) {
    this.ownerUserId = ownerUserId;
  }

  /**
   * 获取项目状态。
   *
   * @return 项目状态编码
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置项目状态。
   *
   * @param status 项目状态编码
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取归档时间。
   *
   * @return 归档时间
   */
  public LocalDateTime getArchivedAt() {
    return archivedAt;
  }

  /**
   * 设置归档时间。
   *
   * @param archivedAt 归档时间
   */
  public void setArchivedAt(LocalDateTime archivedAt) {
    this.archivedAt = archivedAt;
  }

  /**
   * 获取外部系统引用。
   *
   * @return 外部引用标识
   */
  public String getExternalRef() {
    return externalRef;
  }

  /**
   * 设置外部系统引用。
   *
   * @param externalRef 外部引用标识
   */
  public void setExternalRef(String externalRef) {
    this.externalRef = externalRef;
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
