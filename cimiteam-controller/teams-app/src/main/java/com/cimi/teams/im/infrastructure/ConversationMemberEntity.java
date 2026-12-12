package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 会话成员实体，映射数据库表 {@code im_conversation_member}。 */
@TableName("im_conversation_member")
public class ConversationMemberEntity extends BaseEntity {

  private String conversationId;
  private String teamMemberId;
  private String memberType;
  private String userId;
  private String status;
  private LocalDateTime joinedAt;
  private Long joinedSeq;
  private LocalDateTime removedAt;
  private Boolean pinned;
  private Boolean muted;

  public String getConversationId() {
    return conversationId;
  }

  public void setConversationId(String conversationId) {
    this.conversationId = conversationId;
  }

  public String getTeamMemberId() {
    return teamMemberId;
  }

  public void setTeamMemberId(String teamMemberId) {
    this.teamMemberId = teamMemberId;
  }

  public String getMemberType() {
    return memberType;
  }

  public void setMemberType(String memberType) {
    this.memberType = memberType;
  }

  public String getUserId() {
    return userId;
  }

  public void setUserId(String userId) {
    this.userId = userId;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public LocalDateTime getJoinedAt() {
    return joinedAt;
  }

  public void setJoinedAt(LocalDateTime joinedAt) {
    this.joinedAt = joinedAt;
  }

  public Long getJoinedSeq() {
    return joinedSeq;
  }

  public void setJoinedSeq(Long joinedSeq) {
    this.joinedSeq = joinedSeq;
  }

  public LocalDateTime getRemovedAt() {
    return removedAt;
  }

  public void setRemovedAt(LocalDateTime removedAt) {
    this.removedAt = removedAt;
  }

  public Boolean getPinned() {
    return pinned;
  }

  public void setPinned(Boolean pinned) {
    this.pinned = pinned;
  }

  public Boolean getMuted() {
    return muted;
  }

  public void setMuted(Boolean muted) {
    this.muted = muted;
  }
}
