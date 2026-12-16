package com.cimi.teams.notification.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 站内通知持久化实体，映射 {@code nt_notification} 表（{@code phase1-db-schema.md §15.2}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段。
 */
@TableName("nt_notification")
public class NotificationEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 未读状态常量（0 表示未读）。 */
  public static final int IS_READ_FALSE = 0;

  /** 已读状态常量（1 表示已读）。 */
  public static final int IS_READ_TRUE = 1;

  /** 接收人用户 ID。 */
  @TableField("user_id")
  private String userId;

  /** 通知类别（{@code TODO}/{@code MENTION}/{@code TASK}/{@code APPROVAL}/{@code SYSTEM}）。 */
  @TableField("category")
  private String category;

  /** 通知细分类型（如 {@code TODO_ASSIGNED}、{@code MENTIONED} 等）。 */
  @TableField("type")
  private String type;

  /** 通知优先级（{@code NORMAL}/{@code HIGH}/{@code URGENT}）。 */
  @TableField("priority")
  private String priority;

  /** 通知标题。 */
  @TableField("title")
  private String title;

  /** 通知正文。 */
  @TableField("body")
  private String body;

  /** 关联业务对象类型（{@code TODO}/{@code MESSAGE}/{@code TASK}/{@code TEAM}）。 */
  @TableField("ref_type")
  private String refType;

  /** 关联业务对象 ID。 */
  @TableField("ref_id")
  private String refId;

  /** 前端跳转路径。 */
  @TableField("link")
  private String link;

  /** 是否已读（0 未读，1 已读）。 */
  @TableField("is_read")
  private Integer isRead;

  /** 已读时间（北京时间）。 */
  @TableField("read_at")
  private LocalDateTime readAt;

  /**
   * 获取接收人用户 ID。
   *
   * @return 接收人用户 ID
   */
  public String getUserId() {
    return userId;
  }

  /**
   * 设置接收人用户 ID。
   *
   * @param userId 接收人用户 ID
   */
  public void setUserId(String userId) {
    this.userId = userId;
  }

  /**
   * 获取通知类别。
   *
   * @return 通知类别编码
   */
  public String getCategory() {
    return category;
  }

  /**
   * 设置通知类别。
   *
   * @param category 通知类别编码
   */
  public void setCategory(String category) {
    this.category = category;
  }

  /**
   * 获取通知细分类型。
   *
   * @return 通知细分类型
   */
  public String getType() {
    return type;
  }

  /**
   * 设置通知细分类型。
   *
   * @param type 通知细分类型
   */
  public void setType(String type) {
    this.type = type;
  }

  /**
   * 获取通知优先级。
   *
   * @return 通知优先级编码
   */
  public String getPriority() {
    return priority;
  }

  /**
   * 设置通知优先级。
   *
   * @param priority 通知优先级编码
   */
  public void setPriority(String priority) {
    this.priority = priority;
  }

  /**
   * 获取通知标题。
   *
   * @return 通知标题
   */
  public String getTitle() {
    return title;
  }

  /**
   * 设置通知标题。
   *
   * @param title 通知标题
   */
  public void setTitle(String title) {
    this.title = title;
  }

  /**
   * 获取通知正文。
   *
   * @return 通知正文
   */
  public String getBody() {
    return body;
  }

  /**
   * 设置通知正文。
   *
   * @param body 通知正文
   */
  public void setBody(String body) {
    this.body = body;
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
   * 获取前端跳转路径。
   *
   * @return 跳转路径
   */
  public String getLink() {
    return link;
  }

  /**
   * 设置前端跳转路径。
   *
   * @param link 跳转路径
   */
  public void setLink(String link) {
    this.link = link;
  }

  /**
   * 获取已读标记（0 未读，1 已读）。
   *
   * @return 已读标记
   */
  public Integer getIsRead() {
    return isRead;
  }

  /**
   * 设置已读标记（0 未读，1 已读）。
   *
   * @param isRead 已读标记
   */
  public void setIsRead(Integer isRead) {
    this.isRead = isRead;
  }

  /**
   * 获取已读时间。
   *
   * @return 已读时间
   */
  public LocalDateTime getReadAt() {
    return readAt;
  }

  /**
   * 设置已读时间。
   *
   * @param readAt 已读时间
   */
  public void setReadAt(LocalDateTime readAt) {
    this.readAt = readAt;
  }
}
