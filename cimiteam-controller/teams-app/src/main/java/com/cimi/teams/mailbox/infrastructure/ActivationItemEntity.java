package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** Activation 与待办批次关联实体（映射 {@code mb_activation_item}）。 */
@TableName("mb_activation_item")
public class ActivationItemEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** Activation ID。 */
  @TableField("activation_id")
  private String activationId;

  /** 待办条目 ID。 */
  @TableField("mailbox_item_id")
  private String mailboxItemId;

  /** Worker 确认结果（DONE / SKIPPED / FAILED_RETRYABLE / FAILED）。 */
  @TableField("ack_status")
  private String ackStatus;

  /** 确认时间。 */
  @TableField("acked_at")
  private LocalDateTime ackedAt;

  public String getActivationId() {
    return activationId;
  }

  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  public String getMailboxItemId() {
    return mailboxItemId;
  }

  public void setMailboxItemId(String mailboxItemId) {
    this.mailboxItemId = mailboxItemId;
  }

  public String getAckStatus() {
    return ackStatus;
  }

  public void setAckStatus(String ackStatus) {
    this.ackStatus = ackStatus;
  }

  public LocalDateTime getAckedAt() {
    return ackedAt;
  }

  public void setAckedAt(LocalDateTime ackedAt) {
    this.ackedAt = ackedAt;
  }
}
