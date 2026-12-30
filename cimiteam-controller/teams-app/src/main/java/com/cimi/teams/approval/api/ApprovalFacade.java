package com.cimi.teams.approval.api;

import com.cimi.teams.platform.core.response.CursorPageResponse;
import java.util.List;
import java.util.Optional;

/**
 * 待办、审批与人工验收模块对外门面契约（{@code @NamedInterface("api")}）。
 *
 * <p>供 {@code task}、{@code agent}、{@code guard}、{@code mailbox}、{@code im}、{@code mcp}、{@code
 * query} 等模块创建与处理真人待办、作废终态 Activation 待办、扫描逾期升级以及提交绑定产物版本的人工验收。
 */
public interface ApprovalFacade {

  String TASK_DELIVERY = "TASK_DELIVERY";

  void cancelTaskRequests(String teamId, List<String> taskIds, String actor);

  /** 与人工决定和过期扫描串行化，防止挂起时漏掉已经提交的决定。 */
  HumanTodoDto lockPermissionForSuspend(String activationId);

  void voidResourceRequest(String todoId, String grantId, String actor);

  /**
   * 创建一条统一真人待办，并经 {@code NotificationFacade} 发送站内提醒及发布 {@link TodoCreatedEvent}（TD-001）。
   *
   * @param command 创建待办命令
   * @return 已持久化的待办 DTO
   */
  HumanTodoDto createTodo(CreateHumanTodoCommand command);

  /** Create the approval with the ID reserved by the permission evaluator. */
  HumanTodoDto createPermissionTodo(String reservedId, CreateHumanTodoCommand command);

  /**
   * 对真人待办做出多入口唯一决定（CAS 防并发冲突，TD-003 / TD-021 / TD-033 / AG-065）。
   *
   * <p>已作废或已过期抛出 {@code TODO_4221}（R21）；已被其他入口处理或 CAS 并发竞争失败抛出 {@code TODO_4091}；决定取值与待办类型不匹配抛出
   * {@code TODO_4222}。权限待办同步回调 {@code AgentFacade.recordHumanDecision}；验收待办同步更新验收记录并回调 {@code
   * WorkspaceFacade.markArtifactVersionAcceptance}。
   *
   * @param command 决定命令
   * @return 决定后的待办 DTO
   */
  HumanTodoDto decideTodo(DecideTodoCommand command);

  /**
   * Activation 进入终态时，同事务批量作废其名下所有 {@code OPEN} 状态待办，写入 {@code void_reason}（默认 {@code
   * ACTIVATION_ENDED}，R21），同步作废 {@code agt_permission_decision} 并发布 {@link TodoVoidedEvent}。
   *
   * @param activationId Activation ID
   * @param reason 作废原因（为空时默认 {@code ACTIVATION_ENDED}）
   * @return 本次作废的待办条数
   */
  int voidOpenTodosByActivation(String activationId, String reason);

  /**
   * 扫描全部已超时的 {@code OPEN} 状态待办，将其标记为 {@code EXPIRED} 并记录 {@code
   * escalated_at}，向升级人（默认团队负责人）发送站内升级提醒（TD-006）。
   *
   * @return 本次逾期升级的待办条数
   */
  int expireOverdueTodos();

  /**
   * 提交绑定产物版本的人工验收记录（TD-030 / TD-033 / TD-034 / TD-035）。
   *
   * <p>严格校验并绑定 {@code artifactVersionIds}；若同任务存在未决旧轮次验收记录，将其置为 {@code SUPERSEDED}
   * 并作废对应旧待办以实现版本隔离。{@code MANUAL} 模式自动生成 {@code TASK_ACCEPTANCE} 待办；{@code SELF} 模式直接通过并回调 {@code
   * WorkspaceFacade.markArtifactVersionAcceptance}。
   *
   * @param command 提交验收命令
   * @return 创建的验收记录 DTO
   */
  AcceptanceRecordDto submitAcceptance(SubmitAcceptanceCommand command);

  /**
   * 游标分页查询指定用户的待办列表（R29，支持按 {@code status=OPEN|DECIDED|EXPIRED|VOIDED}、{@code kind}、{@code
   * teamId}、{@code overdue} 筛选）。
   *
   * @param userId 用户 ID
   * @param status 可选状态筛选
   * @param kind 可选类型筛选
   * @param teamId 可选团队筛选
   * @param overdue 可选是否仅逾期
   * @param cursor 可选下一页游标
   * @param limit 可选每页条数
   * @return 游标分页待办列表
   */
  CursorPageResponse<HumanTodoDto> listMyTodos(
      String userId,
      String status,
      String kind,
      String teamId,
      Boolean overdue,
      String cursor,
      Integer limit);

  /**
   * 按主键查询待办详情（TD-002）。
   *
   * @param todoId 待办 ID
   * @return 待办详情 DTO，不存在时返回 {@link Optional#empty()}
   */
  Optional<HumanTodoDto> findTodoById(String todoId);

  /**
   * 统计指定用户的待办汇总（按状态与类型聚合，PW-001）。
   *
   * @param userId 用户 ID
   * @return 待办汇总 DTO
   */
  TodoSummaryDto getMyTodoSummary(String userId);

  /**
   * 将待办标记为已读（仅改变通知/阅读状态，不改变业务状态，TD-008）。
   *
   * @param userId 当前用户 ID
   * @param todoId 待办 ID
   * @return 更新后的待办 DTO
   */
  HumanTodoDto markTodoRead(String userId, String todoId);

  /**
   * 查询指定任务的全部轮次验收历史（TD-037）。
   *
   * @param taskId 任务 ID
   * @return 按轮次倒序排列的验收记录列表
   */
  List<AcceptanceRecordDto> listAcceptanceRecords(String taskId);

  Optional<AcceptanceRecordDto> findPendingVerification(String teamId, String id);

  long pendingPermissions(List<String> activations);
}
