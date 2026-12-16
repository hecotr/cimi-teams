package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 消息与任务关联实体，映射数据库表 {@code im_message_task_link}（R12）。 */
@TableName("im_message_task_link")
public class MessageTaskLinkEntity extends BaseEntity {

  private String messageId;
  private String conversationId;
  private String taskId;
  private String linkType;
  private String fileIds;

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

  public String getTaskId() {
    return taskId;
  }

  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  public String getLinkType() {
    return linkType;
  }

  public void setLinkType(String linkType) {
    this.linkType = linkType;
  }

  public String getFileIds() {
    return fileIds;
  }

  public void setFileIds(String fileIds) {
    this.fileIds = fileIds;
  }
}
