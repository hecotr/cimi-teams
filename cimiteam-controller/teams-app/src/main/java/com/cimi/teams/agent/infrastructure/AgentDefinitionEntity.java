package com.cimi.teams.agent.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * Agent 定义持久化实体，映射 {@code agt_agent_definition} 表（{@code phase1-db-schema.md §5.2}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共字段，并声明 {@code @Version} 乐观锁版本号。
 */
@TableName("agt_agent_definition")
public class AgentDefinitionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  private String projectId;
  private String clientKey;
  private String privateUserId;

  @TableField("name")
  private String name;

  /** 能力描述，供路由与选人展示。 */
  @TableField("description")
  private String description;

  /** 头像地址。 */
  @TableField("avatar_url")
  private String avatarUrl;

  /** 执行提供方编码（如 {@code OPENCODE_ACP}）。 */
  @TableField("provider_code")
  private String providerCode;

  /** 状态（{@code ACTIVE} / {@code DISABLED}）。 */
  @TableField("status")
  private String status;

  /** 当前生效版本号（指向 {@code agt_agent_definition_version.version_no}）。 */
  @TableField("current_version_no")
  private Integer currentVersionNo;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  /**
   * 获取 Agent 名称。
   *
   * @return Agent 名称
   */
  public String getName() {
    return name;
  }

  public String getProjectId() {
    return projectId;
  }

  public void setProjectId(String projectId) {
    this.projectId = projectId;
  }

  public String getClientKey() {
    return clientKey;
  }

  public void setClientKey(String clientKey) {
    this.clientKey = clientKey;
  }

  public String getPrivateUserId() {
    return privateUserId;
  }

  public void setPrivateUserId(String privateUserId) {
    this.privateUserId = privateUserId;
  }

  /**
   * 设置 Agent 名称。
   *
   * @param name Agent 名称
   */
  public void setName(String name) {
    this.name = name;
  }

  /**
   * 获取能力描述。
   *
   * @return 能力描述
   */
  public String getDescription() {
    return description;
  }

  /**
   * 设置能力描述。
   *
   * @param description 能力描述
   */
  public void setDescription(String description) {
    this.description = description;
  }

  /**
   * 获取头像地址。
   *
   * @return 头像地址
   */
  public String getAvatarUrl() {
    return avatarUrl;
  }

  /**
   * 设置头像地址。
   *
   * @param avatarUrl 头像地址
   */
  public void setAvatarUrl(String avatarUrl) {
    this.avatarUrl = avatarUrl;
  }

  /**
   * 获取执行提供方编码。
   *
   * @return 执行提供方编码
   */
  public String getProviderCode() {
    return providerCode;
  }

  /**
   * 设置执行提供方编码。
   *
   * @param providerCode 执行提供方编码
   */
  public void setProviderCode(String providerCode) {
    this.providerCode = providerCode;
  }

  /**
   * 获取状态。
   *
   * @return 状态
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置状态。
   *
   * @param status 状态
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取当前生效版本号。
   *
   * @return 当前生效版本号
   */
  public Integer getCurrentVersionNo() {
    return currentVersionNo;
  }

  /**
   * 设置当前生效版本号。
   *
   * @param currentVersionNo 当前生效版本号
   */
  public void setCurrentVersionNo(Integer currentVersionNo) {
    this.currentVersionNo = currentVersionNo;
  }

  /**
   * 获取乐观锁版本号。
   *
   * @return 乐观锁版本号
   */
  public Integer getVersion() {
    return version;
  }

  /**
   * 设置乐观锁版本号。
   *
   * @param version 乐观锁版本号
   */
  public void setVersion(Integer version) {
    this.version = version;
  }
}
