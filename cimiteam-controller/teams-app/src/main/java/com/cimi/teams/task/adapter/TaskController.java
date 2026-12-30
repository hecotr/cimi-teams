package com.cimi.teams.task.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.task.api.AllowedActionsDto;
import com.cimi.teams.task.api.CreateSubtaskCommand;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.CreateTaskFromMessageCommand;
import com.cimi.teams.task.api.SourceMessageDto;
import com.cimi.teams.task.api.SubmitTaskCommand;
import com.cimi.teams.task.api.TaskActivityDto;
import com.cimi.teams.task.api.TaskDependencyDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskGraphDto;
import com.cimi.teams.task.api.TaskListQuery;
import com.cimi.teams.task.api.TaskSubmitResultDto;
import com.cimi.teams.task.api.UpdateTaskCommand;
import com.cimi.teams.task.application.TaskApplicationService;
import com.cimi.teams.task.application.TaskDeliveries;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务中心 REST 控制器（{@code phase1-api.md §8.1 ~ §8.4} 与 {@code §7 POST /messages:toTask}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。覆盖主任务/子任务创建、筛选列表、任务图、编辑、删除、归档、变更历史、 来源消息、分配/原子 CAS
 * 认领/变更负责人与验收人、DAG 依赖增删、状态流转、允许动作查询及消息转任务幂等入口（R12）。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class TaskController {

  /** 幂等请求头名称（R12 / {@code phase1-api.md §0.4}）。 */
  public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

  private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

  private final TaskApplicationService taskService;
  private final CurrentUserResolver currentUserResolver;
  private final TaskDeliveries deliveries;

  /**
   * 构造任务中心 REST 控制器。
   *
   * @param taskService 任务中心应用服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public TaskController(
      TaskApplicationService taskService,
      CurrentUserResolver currentUserResolver,
      TaskDeliveries deliveries) {
    this.deliveries = deliveries;
    this.taskService = Objects.requireNonNull(taskService, "taskService must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 新建根任务（TK-001，{@code POST /api/v1/tasks}）。
   *
   * @param request 新建根任务请求体
   * @return 创建后的任务 DTO
   */
  @PostMapping("/tasks")
  public ApiResponse<TaskDto> createTask(
      @RequestHeader(name = IDEMPOTENCY_KEY_HEADER, required = false) String key,
      @Valid @RequestBody CreateTaskRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    TaskDto created = taskService.createTask(toCreateTaskCommand(request, principal.userId()), key);
    return ApiResponse.ok(created);
  }

  /**
   * 在指定父任务下新建子任务（TK-003，{@code POST /api/v1/tasks/{id}/subtasks}）。
   *
   * @param id 父任务 ID
   * @param request 新建子任务请求体
   * @return 创建后的子任务 DTO
   */
  @PostMapping("/tasks/{id}/subtasks")
  public ApiResponse<TaskDto> createSubtask(
      @RequestHeader(name = IDEMPOTENCY_KEY_HEADER, required = false) String key,
      @PathVariable("id") String id,
      @Valid @RequestBody CreateSubtaskRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    TaskDto created =
        taskService.createSubtask(
            id,
            new CreateSubtaskCommand(
                request.title(),
                request.description(),
                request.completionCriteria(),
                request.assigneeMemberId(),
                request.acceptorMemberId(),
                request.acceptanceMode(),
                request.priority(),
                request.dueAt(),
                request.dependsOn(),
                principal.userId(),
                request.coordination()),
            key);
    return ApiResponse.ok(created);
  }

  /**
   * 按多条件筛选与排序查询任务列表（TK-006，{@code GET /api/v1/tasks}）。
   *
   * @param teamId 团队 ID（可选）
   * @param rootOnly 是否仅查询根任务（可选）
   * @param status 任务状态（可选）
   * @param assigneeMemberId 执行者成员 ID（可选）
   * @param priority 优先级（可选）
   * @param archived 是否已归档（可选，默认 {@code false}）
   * @param keyword 标题关键词（可选）
   * @param sort 排序字段（{@code dueAt} / {@code updatedAt} / {@code priority}）
   * @return 任务列表
   */
  @GetMapping("/tasks")
  public ApiResponse<List<TaskDto>> listTasks(
      @RequestParam(name = "teamId", required = false) String teamId,
      @RequestParam(name = "rootOnly", required = false) Boolean rootOnly,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "assigneeMemberId", required = false) String assigneeMemberId,
      @RequestParam(name = "priority", required = false) String priority,
      @RequestParam(name = "archived", required = false) Boolean archived,
      @RequestParam(name = "keyword", required = false) String keyword,
      @RequestParam(name = "sort", required = false) String sort) {
    var principal = currentUserResolver.requireCurrentUser();
    TaskListQuery query =
        new TaskListQuery(
            teamId, rootOnly, status, assigneeMemberId, priority, archived, keyword, sort);
    return ApiResponse.ok(taskService.listVisibleTasks(query, principal.userId()));
  }

  /**
   * 查询单条任务详情（TK-007，{@code GET /api/v1/tasks/{id}}）。
   *
   * @param id 任务 ID
   * @return 任务详情 DTO
   */
  @GetMapping("/tasks/{id}")
  public ApiResponse<TaskDto> getTask(@PathVariable("id") String id) {
    authorize(id, false);
    TaskDto task =
        taskService
            .findTaskById(id)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "任务不存在: " + id));
    return ApiResponse.ok(task);
  }

  /**
   * 查询任务所属任务图（根任务下全部任务与依赖，TW-021，{@code GET /api/v1/tasks/{id}/graph}）。
   *
   * @param id 根任务或子任务 ID
   * @return 任务图 DTO
   */
  @GetMapping("/tasks/{id}/graph")
  public ApiResponse<TaskGraphDto> getTaskGraph(@PathVariable("id") String id) {
    authorize(id, false);
    return ApiResponse.ok(taskService.getTaskGraph(id));
  }

  /**
   * 编辑任务基本信息（TK-004，{@code PATCH /api/v1/tasks/{id}}）。
   *
   * @param id 任务 ID
   * @param request 编辑请求体
   * @return 更新后的任务 DTO
   */
  @PatchMapping("/tasks/{id}")
  public ApiResponse<TaskDto> updateTask(
      @PathVariable("id") String id, @RequestBody UpdateTaskRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    if (request == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求体不能为空");
    }
    TaskDto updated =
        taskService.updateTask(
            id,
            new UpdateTaskCommand(
                request.title(),
                request.description(),
                request.completionCriteria(),
                request.priority(),
                request.dueAt(),
                request.expectedVersion(),
                principal.userId(),
                request.coordination()));
    return ApiResponse.ok(updated);
  }

  /**
   * 删除未开始且无下游依赖的子任务（TK-005，{@code DELETE /api/v1/tasks/{id}}）。
   *
   * @param id 子任务 ID
   * @return 空成功响应
   */
  @DeleteMapping("/tasks/{id}")
  public ApiResponse<Void> deleteTask(@PathVariable("id") String id) {
    TeamsPrincipal principal = authorize(id, true);
    taskService.deleteTask(id, principal.userId());
    return ApiResponse.ok();
  }

  /**
   * 归档终态根任务（TK-011 / R14，{@code POST /api/v1/tasks/{id}:archive}）。
   *
   * @param id 根任务 ID
   * @param request 乐观锁版本号请求体（可选）
   * @return 归档后的任务 DTO
   */
  @PostMapping("/tasks/{id}:archive")
  public ApiResponse<TaskDto> archiveTask(
      @PathVariable("id") String id, @RequestBody(required = false) VersionOnlyRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.archiveTask(id, expectedVersion, principal.userId()));
  }

  /**
   * 查询任务变更历史列表（TK-010，{@code GET /api/v1/tasks/{id}/change-logs}）。
   *
   * @param id 任务 ID
   * @return 变更历史列表
   */
  @GetMapping("/tasks/{id}/change-logs")
  public ApiResponse<List<TaskActivityDto>> listChangeLogs(@PathVariable("id") String id) {
    authorize(id, false);
    return ApiResponse.ok(taskService.listActivities(id));
  }

  /**
   * 查询任务的来源消息列表（TW-031 / R12，{@code GET /api/v1/tasks/{id}/source-messages}）。
   *
   * @param id 任务 ID
   * @return 来源消息列表（已撤回消息返回 {@code status=RECALLED}）
   */
  @GetMapping("/tasks/{id}/source-messages")
  public ApiResponse<List<SourceMessageDto>> listSourceMessages(@PathVariable("id") String id) {
    authorize(id, false);
    return ApiResponse.ok(taskService.listSourceMessages(id));
  }

  /**
   * 分配任务执行者（TK-020，{@code POST /api/v1/tasks/{id}:assign}）。
   *
   * @param id 任务 ID
   * @param request 分配请求体
   * @return 更新后的任务 DTO
   */
  @PostMapping("/tasks/{id}:assign")
  public ApiResponse<TaskDto> assignTask(
      @PathVariable("id") String id, @Valid @RequestBody AssignTaskRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    return ApiResponse.ok(
        taskService.assignTask(
            id, request.assigneeMemberId(), request.expectedVersion(), principal.userId()));
  }

  /**
   * 原子 CAS 认领任务（TK-021，{@code POST /api/v1/tasks/{id}:claim}）。
   *
   * @param id 任务 ID
   * @param request 乐观锁版本号请求体（可选）
   * @return 认领后的任务 DTO
   */
  @PostMapping("/tasks/{id}:claim")
  public ApiResponse<TaskDto> claimTask(
      @PathVariable("id") String id, @RequestBody(required = false) VersionOnlyRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.claimTask(id, principal.userId(), expectedVersion));
  }

  /**
   * 放弃认领任务（TK-022，{@code POST /api/v1/tasks/{id}:unclaim}）。
   *
   * @param id 任务 ID
   * @param request 乐观锁版本号请求体（可选）
   * @return 更新后的任务 DTO
   */
  @PostMapping("/tasks/{id}:unclaim")
  public ApiResponse<TaskDto> unclaimTask(
      @PathVariable("id") String id, @RequestBody(required = false) VersionOnlyRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.unclaimTask(id, principal.userId(), expectedVersion));
  }

  /**
   * 变更任务业务负责人（TK-025，{@code POST /api/v1/tasks/{id}:changeOwner}）。
   *
   * @param id 任务 ID
   * @param request 变更业务负责人请求体
   * @return 更新后的任务 DTO
   */
  @PostMapping("/tasks/{id}:changeOwner")
  public ApiResponse<TaskDto> changeOwner(
      @PathVariable("id") String id, @Valid @RequestBody ChangeOwnerRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    return ApiResponse.ok(
        taskService.changeBusinessOwner(
            id, request.businessOwnerMemberId(), request.expectedVersion(), principal.userId()));
  }

  /**
   * 变更任务验收人（TK-026，{@code POST /api/v1/tasks/{id}:changeAcceptor}）。
   *
   * @param id 任务 ID
   * @param request 变更验收人请求体
   * @return 更新后的任务 DTO
   */
  @PostMapping("/tasks/{id}:changeAcceptor")
  public ApiResponse<TaskDto> changeAcceptor(
      @PathVariable("id") String id, @Valid @RequestBody ChangeAcceptorRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    return ApiResponse.ok(
        taskService.changeAcceptor(
            id, request.acceptorMemberId(), request.expectedVersion(), principal.userId()));
  }

  /**
   * 添加任务前置依赖（TK-030，{@code POST /api/v1/tasks/{id}/dependencies}）。
   *
   * @param id 后置任务 ID
   * @param request 添加依赖请求体
   * @return 创建的依赖边 DTO
   */
  @PostMapping("/tasks/{id}/dependencies")
  public ApiResponse<TaskDependencyDto> addDependency(
      @PathVariable("id") String id, @Valid @RequestBody AddDependencyRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    return ApiResponse.ok(
        taskService.addDependency(id, request.upstreamTaskId(), principal.userId()));
  }

  /**
   * 删除任务前置依赖（TK-031，{@code DELETE /api/v1/tasks/{id}/dependencies/{dependencyId}}）。
   *
   * @param id 后置任务 ID
   * @param dependencyId 依赖记录 ID
   * @return 空成功响应
   */
  @DeleteMapping("/tasks/{id}/dependencies/{dependencyId}")
  public ApiResponse<Void> removeDependency(
      @PathVariable("id") String id, @PathVariable("dependencyId") String dependencyId) {
    TeamsPrincipal principal = authorize(id, true);
    taskService.removeDependency(id, dependencyId, principal.userId());
    return ApiResponse.ok();
  }

  /**
   * 启动任务（TK-040，{@code POST /api/v1/tasks/{id}:start}）。
   *
   * @param id 任务 ID
   * @param request 乐观锁版本号请求体（可选）
   * @return 启动后的任务 DTO
   */
  @PostMapping("/tasks/{id}:start")
  public ApiResponse<TaskDto> startTask(
      @PathVariable("id") String id, @RequestBody(required = false) VersionOnlyRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.startTask(id, expectedVersion, principal.userId()));
  }

  /**
   * 标记任务阻塞（TK-041，{@code POST /api/v1/tasks/{id}:block}）。
   *
   * @param id 任务 ID
   * @param request 原因与版本号请求体（可选）
   * @return 阻塞后的任务 DTO
   */
  @PostMapping("/tasks/{id}:block")
  public ApiResponse<TaskDto> blockTask(
      @PathVariable("id") String id, @RequestBody(required = false) ReasonVersionRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    String reason = request == null ? null : request.reason();
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.blockTask(id, reason, expectedVersion, principal.userId()));
  }

  /**
   * 解除任务阻塞（TK-041，{@code POST /api/v1/tasks/{id}:unblock}）。
   *
   * @param id 任务 ID
   * @param request 乐观锁版本号请求体（可选）
   * @return 解除阻塞后的任务 DTO
   */
  @PostMapping("/tasks/{id}:unblock")
  public ApiResponse<TaskDto> unblockTask(
      @PathVariable("id") String id, @RequestBody(required = false) VersionOnlyRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.unblockTask(id, expectedVersion, principal.userId()));
  }

  /**
   * 提交任务成果（TK-043，{@code POST /api/v1/tasks/{id}:submit}）。
   *
   * @param id 任务 ID
   * @param request 提交成果请求体（可选）
   * @return 提交结果 DTO
   */
  @PostMapping("/tasks/{id}:submit")
  public ApiResponse<TaskSubmitResultDto> submitTask(
      @PathVariable("id") String id, @RequestBody(required = false) SubmitTaskRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    List<String> artifactVersionIds = request == null ? List.of() : request.artifactVersionIds();
    String note = request == null ? null : request.note();
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    TaskSubmitResultDto result =
        deliveries.submit(
            id,
            new SubmitTaskCommand(artifactVersionIds, note, expectedVersion, principal.userId()));
    return ApiResponse.ok(result);
  }

  /**
   * 暂停任务（TK-044 / R27，{@code POST /api/v1/tasks/{id}:pause}）。
   *
   * @param id 任务 ID
   * @param request 原因与版本号请求体（可选）
   * @return 暂停后的任务 DTO
   */
  @PostMapping("/tasks/{id}:pause")
  public ApiResponse<TaskDto> pauseTask(
      @PathVariable("id") String id, @RequestBody(required = false) ReasonVersionRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    String reason = request == null ? null : request.reason();
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.pauseTask(id, reason, expectedVersion, principal.userId()));
  }

  /**
   * 恢复任务（TK-044 / R27，{@code POST /api/v1/tasks/{id}:resume}）。
   *
   * @param id 任务 ID
   * @param request 乐观锁版本号请求体（可选）
   * @return 恢复后的任务 DTO
   */
  @PostMapping("/tasks/{id}:resume")
  public ApiResponse<TaskDto> resumeTask(
      @PathVariable("id") String id, @RequestBody(required = false) VersionOnlyRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.resumeTask(id, expectedVersion, principal.userId()));
  }

  /**
   * 取消任务并级联取消未完成子任务（TK-045 / R27，{@code POST /api/v1/tasks/{id}:cancel}）。
   *
   * @param id 任务 ID
   * @param request 原因与版本号请求体（可选）
   * @return 取消后的任务 DTO
   */
  @PostMapping("/tasks/{id}:cancel")
  public ApiResponse<TaskDto> cancelTask(
      @PathVariable("id") String id, @RequestBody(required = false) ReasonVersionRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    String reason = request == null ? null : request.reason();
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.cancelTask(id, reason, expectedVersion, principal.userId()));
  }

  /**
   * 标记任务失败（TK-046，{@code POST /api/v1/tasks/{id}:fail}）。
   *
   * @param id 任务 ID
   * @param request 原因与版本号请求体（可选）
   * @return 更新后的任务 DTO
   */
  @PostMapping("/tasks/{id}:fail")
  public ApiResponse<TaskDto> failTask(
      @PathVariable("id") String id, @RequestBody(required = false) ReasonVersionRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    String reason = request == null ? null : request.reason();
    Integer expectedVersion = request == null ? null : request.expectedVersion();
    return ApiResponse.ok(taskService.failTask(id, reason, expectedVersion, principal.userId()));
  }

  @PostMapping("/tasks/{id}:retry")
  public ApiResponse<TaskDto> retryTask(
      @PathVariable("id") String id, @RequestBody ReasonVersionRequest request) {
    TeamsPrincipal principal = authorize(id, true);
    return ApiResponse.ok(
        taskService.retryTask(id, request.reason(), request.expectedVersion(), principal.userId()));
  }

  /**
   * 查询指定任务当前允许执行的动作列表（{@code GET /api/v1/tasks/{id}/allowed-actions}）。
   *
   * @param id 任务 ID
   * @return 允许动作 DTO
   */
  @GetMapping("/tasks/{id}/allowed-actions")
  public ApiResponse<AllowedActionsDto> getAllowedActions(@PathVariable("id") String id) {
    authorize(id, false);
    return ApiResponse.ok(taskService.getAllowedActions(id));
  }

  /**
   * 选定会话消息转为任务（IM-035 / TK-002 / R12，{@code POST /api/v1/messages:toTask}）。
   *
   * <p>必须携带请求头 {@code Idempotency-Key}（长度不超过 128 字符），否则返回 400 {@code COMMON_4000}。
   *
   * @param idempotencyKey 幂等键请求头
   * @param request 消息转任务请求体
   * @return 创建的任务 DTO
   */
  @PostMapping("/messages:toTask")
  public ApiResponse<TaskDto> createTaskFromMessage(
      @RequestHeader(name = IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey,
      @Valid @RequestBody MessageToTaskRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求头 Idempotency-Key 不能为空");
    }
    String normalizedKey = idempotencyKey.trim();
    if (normalizedKey.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000,
          "请求头 Idempotency-Key 长度不能超过 " + MAX_IDEMPOTENCY_KEY_LENGTH + " 字符");
    }
    CreateTaskFromMessageCommand command =
        new CreateTaskFromMessageCommand(
            request.conversationId(),
            request.messageIds(),
            request.fileIds(),
            toCreateTaskCommand(request.task(), principal.userId()));
    taskService.requireSourceAccess(
        request.conversationId(), request.task().teamId(), principal.userId());
    return ApiResponse.ok(
        taskService.createTaskFromMessage(command, normalizedKey, principal.userId()));
  }

  private TeamsPrincipal authorize(String id, boolean write) {
    var principal = currentUserResolver.requireCurrentUser();
    taskService.requireAccess(id, principal.userId(), write);
    return principal;
  }

  private static CreateTaskCommand toCreateTaskCommand(
      CreateTaskRequest request, String operatorId) {
    return new CreateTaskCommand(
        request.teamId(),
        request.teamSessionId(),
        request.title(),
        request.description(),
        request.completionCriteria(),
        request.businessOwnerMemberId(),
        request.assigneeMemberId(),
        request.acceptorMemberId(),
        request.acceptanceMode(),
        request.priority(),
        request.dueAt(),
        Boolean.TRUE.equals(request.autoStart()),
        operatorId,
        request.participationMode());
  }
}
