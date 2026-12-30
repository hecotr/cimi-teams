package com.cimi.teams.admin.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 系统配置持久化实体，映射 {@code sys_config} 表（{@code phase1-db-schema.md §16.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段，并声明 {@code @Version} 乐观锁版本号。
 */
@TableName("sys_config")
public class SysConfigEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 配置键（全局唯一）。 */
  @TableField("key")
  private String key;

  /** 配置值（PostgreSQL {@code jsonb} 序列化文本）。 */
  @TableField("value")
  private String value;

  /** 配置说明。 */
  @TableField("description")
  private String description;

  /** 乐观锁版本号。 */
  @Version
  @TableField("version")
  private Integer version;

  /**
   * 获取配置键。
   *
   * @return 配置键
   */
  public String getKey() {
    return key;
  }

  /**
   * 设置配置键。
   *
   * @param key 配置键
   */
  public void setKey(String key) {
    this.key = key;
  }

  /**
   * 获取配置值 JSON 文本。
   *
   * @return 配置值
   */
  public String getValue() {
    return value;
  }

  /**
   * 设置配置值 JSON 文本。
   *
   * @param value 配置值
   */
  public void setValue(String value) {
    this.value = value;
  }

  /**
   * 获取配置说明。
   *
   * @return 配置说明
   */
  public String getDescription() {
    return description;
  }

  /**
   * 设置配置说明。
   *
   * @param description 配置说明
   */
  public void setDescription(String description) {
    this.description = description;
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
