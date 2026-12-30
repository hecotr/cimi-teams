package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** Activation 执行投影实体（映射 {@code mb_activation}，含 R6 / R7 / R19 / R20 / R25 字段）。 */
@TableName("mb_activation")
public class ActivationEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  @TableField(
      value = "participation_mode",
      updateStrategy = com.baomidou.mybatisplus.annotation.FieldStrategy.NEVER)
  private String participationMode;

  public String getParticipationMode() {
    return participationMode;
  }

  public void setParticipationMode(String value) {
    participationMode = value;
  }

  /** 执行提供方稳定请求 ID（全局唯一）。 */
  @TableField("request_id")
  private String requestId;

  /** 成员会话 ID。 */
  @TableField("member_session_id")
  private String memberSessionId;

  /** Agent 团队成员 ID。 */
  @TableField("team_member_id")
  private String teamMemberId;

  /** 所属协作会话 ID。 */
  @TableField("team_session_id")
  private String teamSessionId;

  /** 所属团队 ID。 */
  @TableField("team_id")
  private String teamId;

  /** 关联任务 ID。 */
  @TableField("task_id")
  private String taskId;

  /** 执行提供方编码。 */
  @TableField("provider_code")
  private String providerCode;

  /** 执行提供方会话 ID。 */
  @TableField("provider_session_id")
  private String providerSessionId;

  /** 领取时的 fencing token。 */
  @TableField("fencing_token")
  private Long fencingToken;

  /** 执行 Worker ID。 */
  @TableField("worker_id")
  private String workerId;

  /** 当前状态（CLAIMED / SUBMITTED / RUNNING / SUCCEEDED / FAILED / CANCELLED / YIELDED / UNKNOWN）。 */
  @TableField("status")
  private String status;

  /** 本批所领待办链路深度的最大值（R25）。 */
  @TableField("chain_depth")
  private Integer chainDepth;

  /** 本次执行流式草稿 ID（R6）。 */
  @TableField("draft_id")
  private String draftId;

  /** 执行尝试序号（从 1 递增）。 */
  @TableField("attempt")
  private Integer attempt;

  /** ACP 停止原因。 */
  @TableField("stop_reason")
  private String stopReason;

  /** 合作式让出类型（NONE / YIELD_CHECKPOINT / YIELD_SUSPEND / YIELD_WAIT_EVENT）。 */
  @TableField("yield_kind")
  private String yieldKind;

  /** 失败是否可重试。 */
  @TableField("retryable")
  private Boolean retryable;

  /** 错误码。 */
  @TableField("error_code")
  private String errorCode;

  /** 错误详情。 */
  @TableField("error_message")
  private String errorMessage;

  /** 落库的正式输出消息 ID。 */
  @TableField("final_message_id")
  private String finalMessageId;

  /** 输入 Token 数。 */
  @TableField("input_tokens")
  private Long inputTokens;

  /** 输出 Token 数。 */
  @TableField("output_tokens")
  private Long outputTokens;

  /** 不含等待的活跃执行时长（毫秒，R7）。 */
  @TableField("active_exec_ms")
  private Long activeExecMs;

  /** 等待人工审批或外部事件的墙钟时长（毫秒，R7）。 */
  @TableField("wait_duration_ms")
  private Long waitDurationMs;

  /** 领取时间。 */
  @TableField("claimed_at")
  private LocalDateTime claimedAt;

  /** 开始执行时间。 */
  @TableField("started_at")
  private LocalDateTime startedAt;

  /** 结束时间。 */
  @TableField("ended_at")
  private LocalDateTime endedAt;

  /** Worker 上报的状态序号（单调递增）。 */
  @TableField("status_seq")
  private Integer statusSeq;

  public String getRequestId() {
    return requestId;
  }

  public void setRequestId(String requestId) {
    this.requestId = requestId;
  }

  public String getMemberSessionId() {
    return memberSessionId;
  }

  public void setMemberSessionId(String memberSessionId) {
    this.memberSessionId = memberSessionId;
  }

  public String getTeamMemberId() {
    return teamMemberId;
  }

  public void setTeamMemberId(String teamMemberId) {
    this.teamMemberId = teamMemberId;
  }

  public String getTeamSessionId() {
    return teamSessionId;
  }

  public void setTeamSessionId(String teamSessionId) {
    this.teamSessionId = teamSessionId;
  }

  public String getTeamId() {
    return teamId;
  }

  public void setTeamId(String teamId) {
    this.teamId = teamId;
  }

  public String getTaskId() {
    return taskId;
  }

  public void setTaskId(String taskId) {
    this.taskId = taskId;
  }

  public String getProviderCode() {
    return providerCode;
  }

  public void setProviderCode(String providerCode) {
    this.providerCode = providerCode;
  }

  public String getProviderSessionId() {
    return providerSessionId;
  }

  public void setProviderSessionId(String providerSessionId) {
    this.providerSessionId = providerSessionId;
  }

  public Long getFencingToken() {
    return fencingToken;
  }

  public void setFencingToken(Long fencingToken) {
    this.fencingToken = fencingToken;
  }

  public String getWorkerId() {
    return workerId;
  }

  public void setWorkerId(String workerId) {
    this.workerId = workerId;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public Integer getChainDepth() {
    return chainDepth;
  }

  public void setChainDepth(Integer chainDepth) {
    this.chainDepth = chainDepth;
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

  public String getStopReason() {
    return stopReason;
  }

  public void setStopReason(String stopReason) {
    this.stopReason = stopReason;
  }

  public String getYieldKind() {
    return yieldKind;
  }

  public void setYieldKind(String yieldKind) {
    this.yieldKind = yieldKind;
  }

  public Boolean getRetryable() {
    return retryable;
  }

  public void setRetryable(Boolean retryable) {
    this.retryable = retryable;
  }

  public String getErrorCode() {
    return errorCode;
  }

  public void setErrorCode(String errorCode) {
    this.errorCode = errorCode;
  }

  public String getErrorMessage() {
    return errorMessage;
  }

  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }

  public String getFinalMessageId() {
    return finalMessageId;
  }

  public void setFinalMessageId(String finalMessageId) {
    this.finalMessageId = finalMessageId;
  }

  public Long getInputTokens() {
    return inputTokens;
  }

  public void setInputTokens(Long inputTokens) {
    this.inputTokens = inputTokens;
  }

  public Long getOutputTokens() {
    return outputTokens;
  }

  public void setOutputTokens(Long outputTokens) {
    this.outputTokens = outputTokens;
  }

  public Long getActiveExecMs() {
    return activeExecMs;
  }

  public void setActiveExecMs(Long activeExecMs) {
    this.activeExecMs = activeExecMs;
  }

  public Long getWaitDurationMs() {
    return waitDurationMs;
  }

  public void setWaitDurationMs(Long waitDurationMs) {
    this.waitDurationMs = waitDurationMs;
  }

  public LocalDateTime getClaimedAt() {
    return claimedAt;
  }

  public void setClaimedAt(LocalDateTime claimedAt) {
    this.claimedAt = claimedAt;
  }

  public LocalDateTime getStartedAt() {
    return startedAt;
  }

  public void setStartedAt(LocalDateTime startedAt) {
    this.startedAt = startedAt;
  }

  public LocalDateTime getEndedAt() {
    return endedAt;
  }

  public void setEndedAt(LocalDateTime endedAt) {
    this.endedAt = endedAt;
  }

  public Integer getStatusSeq() {
    return statusSeq;
  }

  public void setStatusSeq(Integer statusSeq) {
    this.statusSeq = statusSeq;
  }
}
