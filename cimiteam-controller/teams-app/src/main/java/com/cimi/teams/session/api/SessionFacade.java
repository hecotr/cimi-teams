package com.cimi.teams.session.api;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 协作会话与成员会话模块对外门面契约（{@code session.api}）。
 *
 * <p>供 {@code im}、{@code task}、{@code mailbox}、{@code engine}、{@code context}、{@code mcp} 等模块在不越过
 * Spring Modulith 边界的前提下管理 Team Session、Member Session、Provider Session 绑定、{@code consumed_seq}
 * 游标推进（R19）及 MCP 短期凭证生命周期（R24）。
 */
public interface SessionFacade {
  TeamSessionDto forMessage(String teamId, String conversationId, String sessionId);

  /**
   * 幂等确保指定团队会话对应的协作会话（{@code sess_team_session}）存在。
   *
   * <p>任务会话（{@code TASK}）优先按 {@code rootTaskId} 幂等复用；群组会话（{@code DISCUSSION}）按 {@code (teamId,
   * kind, conversationId)} 幂等复用。不存在时自动绑定团队当前配置版本与生效协作定义版本快照并创建。
   *
   * @param teamId 团队 ID
   * @param kind 会话类型（{@code DISCUSSION} / {@code TASK}）
   * @param conversationId 绑定的 IM 会话 ID
   * @param rootTaskId 根任务 ID（{@code TASK} 会话必填，{@code DISCUSSION} 可为 {@code null}）
   * @return 协作会话 DTO
   */
  TeamSessionDto ensureTeamSession(
      String teamId, String kind, String conversationId, String rootTaskId);

  /**
   * 查询指定团队下的全部协作会话列表（按创建时间倒序）。
   *
   * @param teamId 团队 ID
   * @return 协作会话列表
   */
  List<TeamSessionDto> listTeamSessions(String teamId);

  /**
   * 幂等确保指定协作会话内 Agent 成员对应的成员会话（{@code sess_member_session}）存在。
   *
   * <p>同一协作会话内，同一 Agent 成员默认复用同一个活跃或暂停中的成员会话；真人成员不允许创建成员会话。
   *
   * @param teamSessionId 协作会话 ID
   * @param teamMemberId Agent 团队成员 ID
   * @return 成员会话 DTO
   */
  MemberSessionDto ensureMemberSession(String teamSessionId, String teamMemberId);

  /**
   * 按成员会话 ID 查询成员会话。
   *
   * @param memberSessionId 成员会话 ID
   * @return 成员会话 DTO，不存在时返回 {@link Optional#empty()}
   */
  Optional<MemberSessionDto> findMemberSessionById(String memberSessionId);

  /**
   * 按协作会话 ID 与团队成员 ID 查询活跃或暂停中的成员会话。
   *
   * @param teamSessionId 协作会话 ID
   * @param teamMemberId Agent 团队成员 ID
   * @return 成员会话 DTO，不存在时返回 {@link Optional#empty()}
   */
  Optional<MemberSessionDto> findMemberSessionByTeamAndMember(
      String teamSessionId, String teamMemberId);

  /**
   * 回填或更新执行提供方会话 ID（如 OpenCode ACP {@code sessionId}）。
   *
   * @param memberSessionId 成员会话 ID
   * @param providerSessionId 执行提供方会话 ID
   * @return 更新后的成员会话 DTO
   */
  MemberSessionDto updateProviderSessionId(String memberSessionId, String providerSessionId);

  /**
   * 单调递增推进成员会话的 IM 消息消费游标 {@code consumed_seq}（R19：仅在 Activation 进入 {@code SUCCEEDED} 或 {@code
   * YIELDED} 时调用）。
   *
   * <p>若 {@code newConsumedSeq <= currentConsumedSeq}，幂等忽略且不回退游标。
   *
   * @param memberSessionId 成员会话 ID
   * @param newConsumedSeq 新的已消费消息序号（非负）
   * @return 更新后的成员会话 DTO
   */
  MemberSessionDto advanceConsumedSeq(String memberSessionId, long newConsumedSeq);

  /**
   * 为指定成员会话签发或轮换 MCP 短期凭证，同时作废旧凭证并绑定当前 Worker ID（R24）。
   *
   * <p>数据库仅落库 SHA-256 哈希与 {@code credential_worker_id}，原始令牌仅在本次返回值中出现一次。
   *
   * @param memberSessionId 成员会话 ID
   * @param workerId 租约持有者 Worker ID
   * @param ttl 凭证有效期（为 {@code null} 时使用默认 2 小时）
   * @return 签发结果 DTO（含原始令牌与过期时间）
   */
  IssuedMcpCredentialDto issueMcpCredential(String memberSessionId, String workerId, Duration ttl);

  /**
   * 校验 MCP 短期凭证并验证持有者一致性（R24）。
   *
   * <p>校验哈希匹配、未吊销、未过期、成员会话与所属协作会话均处于 {@code ACTIVE} 状态，且 {@code credential_worker_id =
   * expectedHolderWorkerId}。任一条件不满足即抛出 {@code MCP_4031}。
   *
   * @param rawToken 请求头中的原始 Bearer 令牌
   * @param expectedHolderWorkerId 当前租约持有者 Worker ID（来自 {@code mb_lease.holder_worker_id}）
   * @return 校验通过的调用者身份主体 DTO
   */
  McpCredentialPrincipalDto validateMcpCredential(String rawToken, String expectedHolderWorkerId);

  /**
   * 立即吊销指定成员会话当前的 MCP 凭证。
   *
   * @param memberSessionId 成员会话 ID
   */
  void revokeMcpCredential(String memberSessionId);

  /**
   * 当租约持有者发生变化时（如 {@code ClaimBatch} 换主），立即作废旧 Worker 绑定的 MCP 凭证（R24）。
   *
   * @param memberSessionId 成员会话 ID
   * @param newWorkerId 新的租约持有者 Worker ID
   * @return 若发生换主并实际吊销了旧凭证则返回 {@code true}，否则返回 {@code false}
   */
  boolean revokeCredentialIfHolderChanged(String memberSessionId, String newWorkerId);

  Optional<TeamSessionDto> findTeamSessionById(String id);
}
