package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 消息实体，映射数据库表 {@code im_message}。 */
@TableName("im_message")
public class MessageEntity extends BaseEntity {

  private String conversationId;
  private Long seq;
  private String senderMemberId;
  private String senderType;
  private String type;
  private String interactionMode;
  private String visibilityScope;
  private Boolean agentReadable;
  private String classifications;
  private String contextRefs;
  private String content;
  private String contentText;
  private String replyToMessageId;
  private String causationType;
  private String causationId;
  private Integer chainDepth;
  private String activationId;
  private String draftId;
  private Integer attempt;
  private Boolean interrupted;
  private String status;
  private LocalDateTime recalledAt;
  private String recalledBy;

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

  public String getSenderMemberId() {
    return senderMemberId;
  }

  public void setSenderMemberId(String senderMemberId) {
    this.senderMemberId = senderMemberId;
  }

  public String getSenderType() {
    return senderType;
  }

  public void setSenderType(String senderType) {
    this.senderType = senderType;
  }

  public String getType() {
    return type;
  }

  public void setType(String type) {
    this.type = type;
  }

  public String getInteractionMode() {
    return interactionMode;
  }

  public void setInteractionMode(String interactionMode) {
    this.interactionMode = interactionMode;
  }

  public String getVisibilityScope() {
    return visibilityScope;
  }

  public void setVisibilityScope(String visibilityScope) {
    this.visibilityScope = visibilityScope;
  }

  public Boolean getAgentReadable() {
    return agentReadable;
  }

  public void setAgentReadable(Boolean agentReadable) {
    this.agentReadable = agentReadable;
  }

  public String getClassifications() {
    return classifications;
  }

  public void setClassifications(String classifications) {
    this.classifications = classifications;
  }

  public String getContextRefs() {
    return contextRefs;
  }

  public void setContextRefs(String contextRefs) {
    this.contextRefs = contextRefs;
  }

  public String getContent() {
    return content;
  }

  public void setContent(String content) {
    this.content = content;
  }

  public String getContentText() {
    return contentText;
  }

  public void setContentText(String contentText) {
    this.contentText = contentText;
  }

  public String getReplyToMessageId() {
    return replyToMessageId;
  }

  public void setReplyToMessageId(String replyToMessageId) {
    this.replyToMessageId = replyToMessageId;
  }

  public String getCausationType() {
    return causationType;
  }

  public void setCausationType(String causationType) {
    this.causationType = causationType;
  }

  public String getCausationId() {
    return causationId;
  }

  public void setCausationId(String causationId) {
    this.causationId = causationId;
  }

  public Integer getChainDepth() {
    return chainDepth;
  }

  public void setChainDepth(Integer chainDepth) {
    this.chainDepth = chainDepth;
  }

  public String getActivationId() {
    return activationId;
  }

  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  public String getDraftId() {
    return draftId;
  }

  public void setDraftId(String draftId) {
    this.draftId = draftId;
  }

  public Integer getAttempt() {
    return attempt;
  }

  public void setAttempt(Integer attempt) {
    this.attempt = attempt;
  }

  public Boolean getInterrupted() {
    return interrupted;
  }

  public void setInterrupted(Boolean interrupted) {
    this.interrupted = interrupted;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public LocalDateTime getRecalledAt() {
    return recalledAt;
  }

  public void setRecalledAt(LocalDateTime recalledAt) {
    this.recalledAt = recalledAt;
  }

  public String getRecalledBy() {
    return recalledBy;
  }

  public void setRecalledBy(String recalledBy) {
    this.recalledBy = recalledBy;
  }
}
