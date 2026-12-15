package com.cimi.teams.agent.api;

import java.util.List;
import java.util.Optional;

/**
 * Agent 模块对外门面契约（{@code @NamedInterface("api")}）。
 *
 * <p>供团队管理（{@code org}）、审批待办（{@code approval}）、Worker gRPC（{@code engine}/{@code mailbox}）等模块调用，
 * 屏蔽内部持久化表与策略求值细节。
 */
public interface AgentFacade {
  boolean supportsSuspend(String providerCode);

  /**
   * 查询启用（{@code ACTIVE}）状态的 Agent 定义详情（含当前版本配置）。
   *
   * @param agentDefinitionId Agent 定义 ID
   * @return 启用中的 Agent 详情；不存在或已停用时返回 {@link Optional#empty()}
   */
  Optional<AgentProfileDto> findActiveProfile(String agentDefinitionId);

  /**
   * 查询全部处于启用（{@code ACTIVE}）白名单中的 Agent 定义列表。
   *
   * @return 启用中的 Agent 列表
   */
  List<AgentProfileDto> listActiveProfiles();

  /**
   * 对一次工具调用请求执行权限策略评估并持久化决策记录（支持按 {@code (activationId, toolCallId)} 幂等）。
   *
   * <p>策略直接命中时立即返回 {@code DECIDED}；需人工审批时写入 {@code agt_permission_decision} 并返回 {@code PENDING}
   * 票据（含 {@code pattern_hint}，R21）。
   *
   * @param command 工具权限评估命令
   * @return 权限决策记录 DTO
   */
  PermissionDecisionDto evaluateToolPermission(EvaluatePermissionCommand command);

  /**
   * 回填人工权限审批决策；当 {@code rememberInSession=true} 或决策为 {@code ALLOW_ALWAYS}/{@code REJECT_ALWAYS}
   * 时同步写入当前成员会话的记住规则（{@code agt_session_permission_rule}）。
   *
   * @param decisionId 权限决策记录 ID
   * @param decision 人工决策取值（{@code ALLOW_ONCE} / {@code ALLOW_ALWAYS} / {@code REJECT_ONCE} / {@code
   *     REJECT_ALWAYS}）
   * @param rememberInSession 是否在当前成员会话内记住该决策
   * @param patternHint 可选的规则匹配模式提示（为空时回落使用决策记录上的 {@code pattern_hint}）
   * @param actorId 审批服务校验后的处理人 ID
   * @return 更新后的权限决策记录 DTO
   */
  PermissionDecisionDto recordHumanDecision(
      String decisionId,
      String decision,
      boolean rememberInSession,
      String patternHint,
      String actorId);

  /**
   * 当 Activation 进入终态时，同事务批量作废其名下所有未决（{@code PENDING}）权限决策记录，将 {@code source} 标为 {@code
   * VOIDED}（R21）。
   *
   * @param activationId Activation ID
   * @return 本次作废的记录数
   */
  int voidOpenDecisionsByActivation(String activationId);

  /**
   * 按关联的真人待办 ID 查询工具权限决策记录（供 Worker {@code GetPermissionDecision} 周期补查，R17）。
   *
   * @param todoId 真人待办 ID
   * @return 权限决策记录 DTO；不存在时返回 {@link Optional#empty()}
   */
  Optional<PermissionDecisionDto> getDecisionByTodoId(String todoId);

  /** 查询单次执行的工具权限决定，按请求时间排序。 */
  List<PermissionDecisionDto> decisionsForActivation(String activationId);
}
