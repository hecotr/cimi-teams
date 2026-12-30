package com.cimi.teams.context.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 共享上下文条目持久化实体，映射 {@code ctx_item} 表（CX-001）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段。
 */
@TableName("ctx_item")
public class ContextItemEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 作用域类型（{@code CONVERSATION}/{@code TEAM}/{@code TASK}/{@code SESSION}）。 */
  @TableField("scope_type")
  private String scopeType;

  /** 作用域实体 ID。 */
  @TableField("scope_id")
  private String scopeId;

  /**
   * 条目类型（{@code GOAL}/{@code DECISION}/{@code FACT}/{@code ARTIFACT_REF}/{@code MEMORY}/{@code
   * RESOURCE}）。
   */
  @TableField("item_type")
  private String itemType;

  /** 条目标题。 */
  @TableField("title")
  private String title;

  /** 条目正文。 */
  @TableField("content")
  private String content;

  /** 关联业务对象类型。 */
  @TableField("ref_type")
  private String refType;

  /** 关联业务对象 ID。 */
  @TableField("ref_id")
  private String refId;

  /** 条目版本号。 */
  @TableField("version")
  private Integer version;

  /**
   * 获取作用域类型。
   *
   * @return 作用域类型
   */
  public String getScopeType() {
    return scopeType;
  }

  /**
   * 设置作用域类型。
   *
   * @param scopeType 作用域类型
   */
  public void setScopeType(String scopeType) {
    this.scopeType = scopeType;
  }

  /**
   * 获取作用域实体 ID。
   *
   * @return 作用域实体 ID
   */
  public String getScopeId() {
    return scopeId;
  }

  /**
   * 设置作用域实体 ID。
   *
   * @param scopeId 作用域实体 ID
   */
  public void setScopeId(String scopeId) {
    this.scopeId = scopeId;
  }

  /**
   * 获取条目类型。
   *
   * @return 条目类型
   */
  public String getItemType() {
    return itemType;
  }

  /**
   * 设置条目类型。
   *
   * @param itemType 条目类型
   */
  public void setItemType(String itemType) {
    this.itemType = itemType;
  }

  /**
   * 获取条目标题。
   *
   * @return 条目标题
   */
  public String getTitle() {
    return title;
  }

  /**
   * 设置条目标题。
   *
   * @param title 条目标题
   */
  public void setTitle(String title) {
    this.title = title;
  }

  /**
   * 获取条目正文。
   *
   * @return 条目正文
   */
  public String getContent() {
    return content;
  }

  /**
   * 设置条目正文。
   *
   * @param content 条目正文
   */
  public void setContent(String content) {
    this.content = content;
  }

  /**
   * 获取关联业务对象类型。
   *
   * @return 关联对象类型
   */
  public String getRefType() {
    return refType;
  }

  /**
   * 设置关联业务对象类型。
   *
   * @param refType 关联对象类型
   */
  public void setRefType(String refType) {
    this.refType = refType;
  }

  /**
   * 获取关联业务对象 ID。
   *
   * @return 关联对象 ID
   */
  public String getRefId() {
    return refId;
  }

  /**
   * 设置关联业务对象 ID。
   *
   * @param refId 关联对象 ID
   */
  public void setRefId(String refId) {
    this.refId = refId;
  }

  /**
   * 获取条目版本号。
   *
   * @return 条目版本号
   */
  public Integer getVersion() {
    return version;
  }

  /**
   * 设置条目版本号。
   *
   * @param version 条目版本号
   */
  public void setVersion(Integer version) {
    this.version = version;
  }
}
