package com.cimi.teams.task.api;

import java.util.List;
import java.util.Optional;

/**
 * 任务模块对外门面契约（{@code task.api}）。
 *
 * <p>供 {@code approval}、{@code mailbox}、{@code guard}、{@code router}、{@code context}、{@code query}
 * 等其他业务模块在不越过 Spring Modulith 边界的前提下操作任务、子任务、并发认领、DAG 依赖、状态流转与 R27 围栏状态查询。
 */
public interface TaskFacade {

  /**
   * 创建主任务（根任务），自动经 {@code ImFacade} 创建 {@code TASK_THREAD} 并经 {@code WorkspaceFacade} 创建 {@code
   * Task Workspace}（TK-001）。
   *
   * @param command 创建主任务命令
   * @return 创建后的任务 DTO
   */
  TaskDto createTask(CreateTaskCommand command);

  /**
   * 在指定父任务下创建子任务（TK-003）。
   *
   * @param parentTaskId 父任务 ID
   * @param command 创建子任务命令
   * @return 创建后的子任务 DTO
   */
  TaskDto createSubtask(String parentTaskId, CreateSubtaskCommand command);

  /**
   * 按任务 ID 查询任务详情（TK-007）。
   *
   * @param taskId 任务 ID
   * @return 任务详情，不存在时返回 {@link Optional#empty()}
   */
  Optional<TaskDto> findTaskById(String taskId);

  /**
   * 列出指定团队下未归档的全部任务（TK-006）。
   *
   * @param teamId 团队 ID
   * @return 任务列表
   */
  List<TaskDto> listTasksByTeam(String teamId);

  /**
   * 分配任务执行者（TK-020），发布 {@link TaskAssignedEvent}。
   *
   * @param taskId 任务 ID
   * @param assigneeMemberId 目标执行者成员 ID
   * @param expectedVersion 乐观锁期望版本（可为空）
   * @param operatorId 操作人 ID
   * @return 更新后的任务 DTO
   */
  TaskDto assignTask(
      String taskId, String assigneeMemberId, Integer expectedVersion, String operatorId);

  /**
   * 原子 CAS 并发认领任务（TK-021）；若已被他人认领抛出 409 {@code TASK_4091}。
   *
   * @param taskId 任务 ID
   * @param claimantMemberId 认领者成员 ID
   * @param expectedVersion 乐观锁期望版本（可为空）
   * @return 认领后的任务 DTO
   */
  TaskDto claimTask(String taskId, String claimantMemberId, Integer expectedVersion);

  /**
   * 驱动任务状态机流转（TK-040 ~ TK-046）。
   *
   * @param taskId 任务 ID
   * @param command 状态机命令名称（如 {@code START} / {@code BLOCK} / {@code UNBLOCK} / {@code COMPLETE}）
   * @param reason 流转原因（可选）
   * @param expectedVersion 乐观锁期望版本（可为空）
   * @param operatorId 操作人 ID
   * @return 流转后的任务 DTO
   */
  TaskDto transitionStatus(
      String taskId, String command, String reason, Integer expectedVersion, String operatorId);

  /**
   * 暂停任务并发布 {@link TaskPausedEvent}（TK-044 / R27）。
   *
   * @param taskId 任务 ID
   * @param reason 暂停原因
   * @param expectedVersion 乐观锁期望版本（可为空）
   * @param operatorId 操作人 ID
   * @return 暂停后的任务 DTO
   */
  TaskDto pauseTask(String taskId, String reason, Integer expectedVersion, String operatorId);

  /**
   * 恢复任务、重检前置依赖并发布 {@link TaskResumedEvent}（TK-044 / R27）。
   *
   * @param taskId 任务 ID
   * @param expectedVersion 乐观锁期望版本（可为空）
   * @param operatorId 操作人 ID
   * @return 恢复后的任务 DTO
   */
  TaskDto resumeTask(String taskId, Integer expectedVersion, String operatorId);

  /**
   * 取消任务，级联取消未完成子任务并发布 {@link TaskCancelledEvent}（TK-045 / R27）。
   *
   * @param taskId 任务 ID
   * @param reason 取消原因
   * @param expectedVersion 乐观锁期望版本（可为空）
   * @param operatorId 操作人 ID
   * @return 取消后的任务 DTO
   */
  TaskDto cancelTask(String taskId, String reason, Integer expectedVersion, String operatorId);

  /**
   * 判断指定任务（或其所属根任务）是否处于暂停或已取消状态（供 {@code mailbox} / {@code guard} 执行 R27 {@code No-New-Hops} 围栏校验）。
   *
   * @param taskId 任务 ID
   * @return 若任务不存在、自身或根任务处于 {@code PAUSED} / {@code CANCELLED} 状态则返回 {@code true}
   */
  boolean isTaskPausedOrCancelled(String taskId);

  /**
   * 添加任务前置依赖并进行 DAG 无环校验（TK-030）；若形成环路抛出 422 {@code TASK_4221}。
   *
   * @param downstreamTaskId 后置任务 ID
   * @param upstreamTaskId 前置任务 ID
   * @param operatorId 操作人 ID
   * @return 创建的依赖边 DTO
   */
  TaskDependencyDto addDependency(
      String downstreamTaskId, String upstreamTaskId, String operatorId);

  /**
   * 选定会话消息转为任务（IM-035 / TK-002 / R12），必须携带 {@code Idempotency-Key}，写入 {@code SOURCE} 与 {@code CARD}
   * 关联并在原会话发送任务卡片消息。
   *
   * @param command 消息转任务命令
   * @param idempotencyKey 幂等键（非空）
   * @param principalId 调用主体标识（用于幂等隔离）
   * @return 创建的任务 DTO（幂等重放时返回原任务）
   */
  TaskDto createTaskFromMessage(
      CreateTaskFromMessageCommand command, String idempotencyKey, String principalId);
}
