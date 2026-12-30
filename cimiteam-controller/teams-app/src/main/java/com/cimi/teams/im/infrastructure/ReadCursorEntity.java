package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 成员已读游标实体，映射数据库表 {@code im_read_cursor}。 */
@TableName("im_read_cursor")
public class ReadCursorEntity extends BaseEntity {

  private String conversationId;
  private String teamMemberId;
  private Long lastReadSeq;
  private LocalDateTime lastReadAt;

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

  public Long getLastReadSeq() {
    return lastReadSeq;
  }

  public void setLastReadSeq(Long lastReadSeq) {
    this.lastReadSeq = lastReadSeq;
  }

  public LocalDateTime getLastReadAt() {
    return lastReadAt;
  }

  public void setLastReadAt(LocalDateTime lastReadAt) {
    this.lastReadAt = lastReadAt;
  }
}
