package com.cimi.teams.context.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * 会话分段摘要持久化实体，映射 {@code ctx_summary} 表（{@code phase1-db-schema.md §14.1}）。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共审计与逻辑删除字段。
 */
@TableName("ctx_summary")
public class ContextSummaryEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属会话 ID。 */
  @TableField("conversation_id")
  private String conversationId;

  /** 摘要覆盖的起始消息序号（含）。 */
  @TableField("from_seq")
  private Long fromSeq;

  /** 摘要覆盖的结束消息序号（含）。 */
  @TableField("to_seq")
  private Long toSeq;

  /** 摘要正文。 */
  @TableField("summary")
  private String summary;

  /** 生成摘要的模型标识。 */
  @TableField("model")
  private String model;

  /** 是否已被更大范围的摘要替代。 */
  @TableField("superseded")
  private Boolean superseded;

  /**
   * 获取所属会话 ID。
   *
   * @return 所属会话 ID
   */
  public String getConversationId() {
    return conversationId;
  }

  /**
   * 设置所属会话 ID。
   *
   * @param conversationId 所属会话 ID
   */
  public void setConversationId(String conversationId) {
    this.conversationId = conversationId;
  }

  /**
   * 获取起始消息序号。
   *
   * @return 起始消息序号
   */
  public Long getFromSeq() {
    return fromSeq;
  }

  /**
   * 设置起始消息序号。
   *
   * @param fromSeq 起始消息序号
   */
  public void setFromSeq(Long fromSeq) {
    this.fromSeq = fromSeq;
  }

  /**
   * 获取结束消息序号。
   *
   * @return 结束消息序号
   */
  public Long getToSeq() {
    return toSeq;
  }

  /**
   * 设置结束消息序号。
   *
   * @param toSeq 结束消息序号
   */
  public void setToSeq(Long toSeq) {
    this.toSeq = toSeq;
  }

  /**
   * 获取摘要正文。
   *
   * @return 摘要正文
   */
  public String getSummary() {
    return summary;
  }

  /**
   * 设置摘要正文。
   *
   * @param summary 摘要正文
   */
  public void setSummary(String summary) {
    this.summary = summary;
  }

  /**
   * 获取生成摘要的模型标识。
   *
   * @return 模型标识
   */
  public String getModel() {
    return model;
  }

  /**
   * 设置生成摘要的模型标识。
   *
   * @param model 模型标识
   */
  public void setModel(String model) {
    this.model = model;
  }

  /**
   * 获取是否已被替代标记。
   *
   * @return 是否已被替代
   */
  public Boolean getSuperseded() {
    return superseded;
  }

  /**
   * 设置是否已被替代标记。
   *
   * @param superseded 是否已被替代
   */
  public void setSuperseded(Boolean superseded) {
    this.superseded = superseded;
  }
}
