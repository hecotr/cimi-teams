package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 成员会话独占租约实体（映射 {@code mb_lease}，保证单成员会话串行执行与 R18 fencing token 单调递增）。 */
@TableName("mb_lease")
public class MailboxLeaseEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 成员会话 ID（唯一）。 */
  @TableField("member_session_id")
  private String memberSessionId;

  /** 单调递增 fencing token（领取、释放、确认与对账接管均 +1，R18）。 */
  @TableField("fencing_token")
  private Long fencingToken;

  /** 当前租约持有者 Worker ID（空闲时为空）。 */
  @TableField("holder_worker_id")
  private String holderWorkerId;

  /** 当前租约绑定的 Activation ID（空闲时为空）。 */
  @TableField("activation_id")
  private String activationId;

  /** 租约到期时间（空闲时为空）。 */
  @TableField("expires_at")
  private LocalDateTime expiresAt;

  public String getMemberSessionId() {
    return memberSessionId;
  }

  public void setMemberSessionId(String memberSessionId) {
    this.memberSessionId = memberSessionId;
  }

  public Long getFencingToken() {
    return fencingToken;
  }

  public void setFencingToken(Long fencingToken) {
    this.fencingToken = fencingToken;
  }

  public String getHolderWorkerId() {
    return holderWorkerId;
  }

  public void setHolderWorkerId(String holderWorkerId) {
    this.holderWorkerId = holderWorkerId;
  }

  public String getActivationId() {
    return activationId;
  }

  public void setActivationId(String activationId) {
    this.activationId = activationId;
  }

  public LocalDateTime getExpiresAt() {
    return expiresAt;
  }

  public void setExpiresAt(LocalDateTime expiresAt) {
    this.expiresAt = expiresAt;
  }
}
