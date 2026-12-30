package com.cimi.teams.agent.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 执行提供方持久化实体，映射 {@code agt_provider} 表（{@code phase1-db-schema.md §5.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共字段，并声明 {@code @Version} 乐观锁版本号。
 */
@TableName("agt_provider")
public class AgentProviderEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 提供方编码（{@code OPENCODE_ACP} / {@code CIMI_HARNESS}）。 */
  @TableField("code")
  private String code;

  /** 提供方展示名称。 */
  @TableField("name")
  private String name;

  /** 状态（{@code ACTIVE} / {@code DISABLED}）。 */
  @TableField("status")
  private String status;

  /** 能力声明 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("capabilities")
  private String capabilities;

  /** 提供方级配置 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("config")
  private String config;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  /**
   * 获取提供方编码。
   *
   * @return 提供方编码
   */
  public String getCode() {
    return code;
  }

  /**
   * 设置提供方编码。
   *
   * @param code 提供方编码
   */
  public void setCode(String code) {
    this.code = code;
  }

  /**
   * 获取提供方展示名称。
   *
   * @return 提供方展示名称
   */
  public String getName() {
    return name;
  }

  /**
   * 设置提供方展示名称。
   *
   * @param name 提供方展示名称
   */
  public void setName(String name) {
    this.name = name;
  }

  /**
   * 获取提供方状态。
   *
   * @return 状态
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置提供方状态。
   *
   * @param status 状态
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取能力声明 JSON。
   *
   * @return 能力声明 JSON
   */
  public String getCapabilities() {
    return capabilities;
  }

  /**
   * 设置能力声明 JSON。
   *
   * @param capabilities 能力声明 JSON
   */
  public void setCapabilities(String capabilities) {
    this.capabilities = capabilities;
  }

  /**
   * 获取提供方级配置 JSON。
   *
   * @return 提供方级配置 JSON
   */
  public String getConfig() {
    return config;
  }

  /**
   * 设置提供方级配置 JSON。
   *
   * @param config 提供方级配置 JSON
   */
  public void setConfig(String config) {
    this.config = config;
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
