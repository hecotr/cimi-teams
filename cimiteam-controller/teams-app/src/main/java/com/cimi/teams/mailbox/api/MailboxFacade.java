package com.cimi.teams.mailbox.api;

import com.cimi.teams.im.api.StreamSnapshotDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Mailbox 与 Activation 核心执行模块对外门面契约（{@code @NamedInterface("api")}）。
 *
 * <p>涵盖待办入队、批量领取（R16/R22/R24）、租约续期与释放（R18）、Turn
 * 终态提交（R6/R7/R19/R21）、人工取消与级联取消（R27）、定时唤醒扫描（R16）、{@code ReportAlive} 故障对账（R20）、工具权限票据（R17/R21）及 MCP
 * 令牌与租约一致性校验（R24）。
 */
public interface MailboxFacade {

  /**
   * 批量写入 Agent 待办并经 Outbox 发布 {@code mailbox.ready} 唤醒通知。
   *
   * @param commands 待办入队命令列表
   * @return 实际新入队的待办 DTO 列表（按 {@code dedupKey} 幂等去重）
   */
  List<MailboxItemDto> enqueueItems(List<EnqueueMailboxItemCommand> commands);

  /**
   * 为指定成员会话领取一批到期可领待办（R16 / R22 / R24）。
   *
   * <p>无到期可领待办时返回空批次，不递增 {@code fencing_token}、不占租约、不建 Activation（R16）；团队并发达上限（排除审批等待中）时抛出 {@code
   * MB_4291}（R16/R22）；换主时吊销旧 MCP 凭证（R24）。
   *
   * @param memberSessionId 成员会话 ID
   * @param workerId 领取 Worker ID
   * @param maxItems 最大领取条数（<=0 默认 20）
   * @return 领取结果 DTO
   */
  ClaimBatchResultDto claimBatch(String memberSessionId, String workerId, int maxItems);

  /**
   * 续期成员会话租约（R18：校验统一 fencing 条件且 {@code expires_at >= now()}，不满足抛 {@code MB_4091}）。
   *
   * @param memberSessionId 成员会话 ID
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @return 续期后的租约过期时间
   */
  LocalDateTime renewLease(String memberSessionId, String activationId, long fencingToken);

  /**
   * 主动释放租约（R18：校验统一 fencing 条件，将未确认待办退回 {@code READY}，释放时 {@code fencing_token + 1} 并清空持有者）。
   *
   * @param memberSessionId 成员会话 ID
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param reason 释放原因
   */
  void releaseLease(String memberSessionId, String activationId, long fencingToken, String reason);

  /**
   * 逐条确认待办处理结果并释放租约（R18：释放时 {@code fencing_token + 1} 并清空持有者）。
   *
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param acks 单条确认结果列表
   * @return 确认结果（指示是否还有更多 {@code READY} 待办）
   */
  AckBatchResultDto ackBatch(String activationId, long fencingToken, List<ItemAckCommand> acks);

  /**
   * 上报 Activation 状态流转（{@code SUBMITTED} / {@code RUNNING} / {@code UNKNOWN}，按 {@code status_seq}
   * 单调防乱序，并校验 R18 fencing）。
   *
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param statusSeq 单调递增状态序号
   * @param status 上报状态
   * @param providerSessionId 执行提供方会话 ID（非空时回填）
   * @param at 上报时间
   */
  void reportActivationState(
      String activationId,
      long fencingToken,
      int statusSeq,
      String status,
      String providerSessionId,
      LocalDateTime at);

  /**
   * 处理流式进度事件并转发至 IM 流式草稿通道（R5 / R6 / R18）。
   *
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param seq 事件序号
   * @param draftId 草稿 ID
   * @param attempt 尝试序号
   * @param frameType 帧类型（{@code STREAM_DELTA} / {@code STREAM_TOOL} / {@code STREAM_PLAN}）
   * @param deltaText 增量文本（可选）
   * @param toolCallId 工具调用 ID（可选）
   * @param toolTitle 工具标题（可选）
   * @param toolKind 工具类型（可选）
   * @param toolStatus 工具状态（可选）
   * @param planEntries 计划条目（可选）
   */
  void recordStreamProgress(
      String activationId,
      long fencingToken,
      long seq,
      String draftId,
      int attempt,
      String frameType,
      String deltaText,
      String toolCallId,
      String toolTitle,
      String toolKind,
      String toolStatus,
      List<Map<String, Object>> planEntries);

  /**
   * Turn 终态提交（R6 / R7 / R18 / R19 / R21）。
   *
   * <p>通过非终态 CAS 保证幂等（R7）；仅 {@code SUCCEEDED}/{@code YIELDED} 推进 {@code consumed_seq}（R19）；写入用量账本（含
   * {@code active_exec_ms}，R7）；同事务作废未决待办与权限决策（R21）；按 R6 向 IM 发送终止帧。
   *
   * @param command Turn 终态提交命令
   * @return 提交结果（含正式消息 ID 与序号）
   */
  CompleteTurnResultDto completeTurn(CompleteTurnCommand command);

  /**
   * 人工或系统取消指定在途 Activation（R27：同事务取消该会话内 {@code chain_depth > 0} 的 {@code READY} 待办，并经 {@code
   * WorkerControlBus} 下发 {@code CANCEL_ACTIVATION}）。
   *
   * @param activationId Activation ID
   * @param reason 取消原因
   * @param operatorId 操作人 ID
   * @return 取消后的 Activation 摘要 DTO
   */
  ActivationDto cancelActivation(String activationId, String reason, String operatorId);

  /**
   * 查询 Activation 执行详情（R23：含 {@code timeline}、{@code toolCalls}、{@code permissionDecisions}）。
   *
   * @param activationId Activation ID
   * @return Activation 详情 DTO
   */
  ActivationDetailDto getActivationDetail(String activationId);

  /**
   * 按团队分页/限量查询 Activation 列表（按 {@code claimed_at} 倒序）。
   *
   * @param teamId 团队 ID
   * @param status 可选状态过滤
   * @param limit 返回上限（默认 50，最大 200）
   * @return Activation 摘要列表
   */
  List<ActivationDto> listTeamActivations(String teamId, String status, int limit);

  /**
   * 查询指定 Activation 的实时流式草稿快照（R5 / R6）。
   *
   * @param activationId Activation ID
   * @return 草稿快照
   */
  Optional<StreamSnapshotDto> getStreamSnapshot(String activationId);

  /**
   * 获取结构化协作事实包（对应 gRPC {@code ContextService.GetActivationContext}，校验 R18 fencing）。
   *
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param forceBootstrap 是否强制返回完整 L1 引导信息
   * @return 结构化上下文 DTO
   */
  ActivationContextDto getActivationContext(
      String activationId, long fencingToken, boolean forceBootstrap);

  /**
   * 为持有租约的成员会话签发或轮换 MCP 短期凭证（R18 / R24）。
   *
   * @param memberSessionId 成员会话 ID
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @return MCP 端点地址与短期凭证
   */
  IssuedMcpEndpointDto issueMcpCredential(
      String memberSessionId, String activationId, long fencingToken);

  /**
   * 请求工具调用权限（R18 / R21：策略命中立即返回 {@code DECIDED}；需人工审批时同事务创建 {@code PERMISSION_APPROVAL} 待办并返回
   * {@code PENDING}）。
   *
   * @param command 权限请求命令
   * @return 权限票据结果
   */
  PermissionRequestResultDto requestPermission(PermissionRequestCommand command);

  /**
   * 幂等补查工具权限审批结果（R17 / R18 / R21）。
   *
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param todoId 真人待办 ID
   * @return 权限决策状态
   */
  PermissionDecisionQueryResultDto getPermissionDecision(
      String activationId, long fencingToken, String todoId);

  /**
   * 扫描所有存在到期 {@code READY} 待办且当前无有效租约的成员会话，补发 {@code mailbox.ready} Outbox 事件（R16 {@code
   * mailbox-wake-scan}）。
   *
   * @param maxSessions 单次扫描最大成员会话数
   * @return 本次补发唤醒通知的成员会话数
   */
  int scanWakeableSessions(int maxSessions);

  /**
   * Worker 周期存活上报与故障对账（R20）。
   *
   * <p>1）该 Worker 持有租约且已过期但仍在 {@code runningActivationIds} 中的，以及已取消但仍在跑的，加入 {@code
   * activationIdsToAbort}；2）该 Worker 持有租约且已过期、或本应在该 Worker 运行但不在 {@code runningActivationIds} 中的在途
   * Activation，标为 {@code FAILED(retryable=true)}、{@code fencing_token + 1}、待办退回 {@code READY}，并按 R6
   * 读草稿快照落 {@code interrupted=true} 消息发 {@code STREAM_ABORT}。
   *
   * @param workerId 上报 Worker ID
   * @param runningActivationIds 该 Worker 当前仍在运行的 Activation ID 列表
   * @return 对账结果（含要求中止的列表与失联回收数量）
   */
  ReportAliveResultDto reconcileByReportAlive(String workerId, List<String> runningActivationIds);

  /**
   * 校验 MCP Bearer 令牌并核验当前成员会话存在在途 Activation 且 {@code mb_lease.holder_worker_id =
   * credential_worker_id}（R24），不满足抛 {@code MCP_4031}。
   *
   * @param rawBearerToken 原始 Bearer 令牌（允许含 {@code Bearer } 前缀）
   * @return 校验通过的在途 Activation 上下文
   */
  McpActiveActivationDto validateMcpSessionAndGetActiveActivation(String rawBearerToken);
}
