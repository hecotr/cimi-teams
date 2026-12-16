package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 结构化 @ 提及实体，映射数据库表 {@code im_message_mention}（含 {@code seq} 字段，R8）。 */
@TableName("im_message_mention")
public class MessageMentionEntity extends BaseEntity {

  private String messageId;
  private String conversationId;
  private Long seq;
  private String targetType;
  private String targetMemberId;
  private String targetUserId;

  public String getMessageId() {
    return messageId;
  }

  public void setMessageId(String messageId) {
    this.messageId = messageId;
  }

  public String getConversationId() {
    return conversationId;
  }

  public void setConversationId(String conversationId) {
    this.conversationId = conversationId;
  }

  public Long getSeq() {
    return seq;
  }

  public void setSeq(Long seq) {
    this.seq = seq;
  }

  public String getTargetType() {
    return targetType;
  }

  public void setTargetType(String targetType) {
    this.targetType = targetType;
  }

  public String getTargetMemberId() {
    return targetMemberId;
  }

  public void setTargetMemberId(String targetMemberId) {
    this.targetMemberId = targetMemberId;
  }

  public String getTargetUserId() {
    return targetUserId;
  }

  public void setTargetUserId(String targetUserId) {
    this.targetUserId = targetUserId;
  }
}
