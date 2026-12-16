package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 消息发送幂等去重实体，映射数据库表 {@code im_message_send_dedup}。 */
@TableName("im_message_send_dedup")
public class MessageSendDedupEntity extends BaseEntity {

  private String senderMemberId;
  private String clientMsgId;
  private String messageId;
  private Long seq;
  private String conversationId;

  public String getSenderMemberId() {
    return senderMemberId;
  }

  public void setSenderMemberId(String senderMemberId) {
    this.senderMemberId = senderMemberId;
  }

  public String getClientMsgId() {
    return clientMsgId;
  }

  public void setClientMsgId(String clientMsgId) {
    this.clientMsgId = clientMsgId;
  }

  public String getMessageId() {
    return messageId;
  }

  public void setMessageId(String messageId) {
    this.messageId = messageId;
  }

  public Long getSeq() {
    return seq;
  }

  public void setSeq(Long seq) {
    this.seq = seq;
  }

  public String getConversationId() {
    return conversationId;
  }

  public void setConversationId(String conversationId) {
    this.conversationId = conversationId;
  }
}
