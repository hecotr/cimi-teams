package com.cimi.teams.approval.adapter;

import com.cimi.teams.approval.api.AcceptanceRecordDto;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.DecideTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.SubmitAcceptanceCommand;
import com.cimi.teams.approval.api.TodoSummaryDto;
import com.cimi.teams.approval.domain.HumanTodoType;
import com.cimi.teams.approval.domain.TodoDecisionValue;
import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.workspace.api.TaskWorkspaceAccess;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * 统一真人待办、审批与人工验收 REST 控制器（{@code phase1-api.md §9}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。覆盖个人待办列表（支持 {@code
 * status=OPEN|DECIDED|EXPIRED|VOIDED}，R29）、待办汇总、待办详情、多入口唯一决定（{@code :decide}）、回答提问（{@code
 * :answer}）、标已读（{@code :read}）、任务发起审批及人工验收提交/历史查询接口。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class TodoController {

  private static final String TARGET_TYPE_TASK = "TASK";

  private final ApprovalFacade approvalFacade;
  private final CurrentUserResolver currentUserResolver;
  private final ObjectMapper objectMapper;
  private final TaskWorkspaceAccess tasks;
  private final WorkspaceFacade workspace;

  /**
   * Spring 自动装配构造器。
   *
   * @param approvalFacade 审批与待办应用门面
   * @param currentUserResolver 当前登录主体解析器
   * @param objectMapperProvider 可选 Jackson 3 ObjectMapper
   */
  @Autowired
  public TodoController(
      ApprovalFacade approvalFacade,
      CurrentUserResolver currentUserResolver,
      ObjectProvider<ObjectMapper> objectMapperProvider,
      TaskWorkspaceAccess tasks,
      WorkspaceFacade workspace) {
    this(
        approvalFacade,
        currentUserResolver,
        objectMapperProvider.getIfAvailable(ObjectMapper::new),
        tasks,
        workspace);
  }

  /**
   * 显式构造器（便于 MockMvc 单元测试）。
   *
   * @param approvalFacade 审批与待办应用门面
   * @param currentUserResolver 当前登录主体解析器
   * @param objectMapper Jackson 3 ObjectMapper
   */
  public TodoController(
      ApprovalFacade approvalFacade,
      CurrentUserResolver currentUserResolver,
      ObjectMapper objectMapper,
      TaskWorkspaceAccess tasks,
      WorkspaceFacade workspace) {
    this.tasks = tasks;
    this.workspace = workspace;
    this.approvalFacade = approvalFacade;
    this.currentUserResolver = currentUserResolver;
    this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
  }

  /**
   * 查询当前登录用户的待办列表（{@code GET /api/v1/me/todos}，R29）。
   *
   * @param status 可选状态筛选（{@code OPEN}/{@code DECIDED}/{@code EXPIRED}/{@code VOIDED}）
   * @param kind 可选类型筛选
   * @param teamId 可选团队 ID 筛选
   * @param overdue 可选是否仅返回已逾期
   * @param cursor 可选游标
   * @param limit 可选每页条数
   * @return 游标分页待办列表
   */
  @GetMapping("/me/todos")
  public ApiResponse<CursorPageResponse<HumanTodoDto>> listMyTodos(
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "kind", required = false) String kind,
      @RequestParam(name = "teamId", required = false) String teamId,
      @RequestParam(name = "overdue", required = false) Boolean overdue,
      @RequestParam(name = "cursor", required = false) String cursor,
      @RequestParam(name = "limit", required = false) Integer limit) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        approvalFacade.listMyTodos(
            principal.userId(), status, kind, teamId, overdue, cursor, limit));
  }

  /**
   * 查询当前用户的待办数量汇总（{@code GET /api/v1/me/todos/summary}，PW-001）。
   *
   * @return 待办汇总响应
   */
  @GetMapping("/me/todos/summary")
  public ApiResponse<TodoSummaryDto> getMyTodoSummary() {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(approvalFacade.getMyTodoSummary(principal.userId()));
  }

  /**
   * 查询单条待办详情（{@code GET /api/v1/todos/{id}}，TD-002）。
   *
   * @param id 待办 ID
   * @return 待办详情
   */
  @GetMapping("/todos/{id}")
  public ApiResponse<HumanTodoDto> getTodo(@PathVariable("id") String id) {
    var user = currentUserResolver.requireCurrentUser().userId();
    HumanTodoDto dto =
        approvalFacade
            .findTodoById(id)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "待办不存在"));
    if (!user.equals(dto.assigneeUserId())
        && !user.equals(dto.escalateToUserId())
        && !user.equals(dto.requestedByMemberId()))
      throw new BizException(CommonErrorCode.COMMON_4030, "无权查看此待办");
    return ApiResponse.ok(dto);
  }

  /**
   * 处理待办（多入口唯一决定 CAS，{@code POST /api/v1/todos/{id}:decide}，TD-003 / TD-021 / TD-033）。
   *
   * @param id 待办 ID
   * @param request 决定请求体
   * @return 决定后的待办详情
   */
  @PostMapping("/todos/{id}:decide")
  public ApiResponse<HumanTodoDto> decideTodo(
      @PathVariable("id") String id, @RequestBody DecideTodoRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (request == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求体不能为空");
    }
    HumanTodoDto result =
        approvalFacade.decideTodo(
            new DecideTodoCommand(
                id,
                principal.userId(),
                request.decision(),
                request.comment(),
                request.reworkTarget(),
                request.via(),
                request.expectedVersion(),
                Boolean.TRUE.equals(request.rememberInSession()),
                request.patternHint()));
    return ApiResponse.ok(result);
  }

  /**
   * 回答 Agent 提问（{@code POST /api/v1/todos/{id}:answer}，TD-004）。
   *
   * @param id 待办 ID
   * @param request 答复请求体
   * @return 决定后的待办详情
   */
  @PostMapping("/todos/{id}:answer")
  public ApiResponse<HumanTodoDto> answerTodo(
      @PathVariable("id") String id, @RequestBody AnswerTodoRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (request == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求体不能为空");
    }
    HumanTodoDto result =
        approvalFacade.decideTodo(
            new DecideTodoCommand(
                id,
                principal.userId(),
                TodoDecisionValue.ANSWERED.name(),
                request.answer(),
                null,
                request.via(),
                request.expectedVersion(),
                false,
                null));
    return ApiResponse.ok(result);
  }

  /**
   * 将待办标记为已读（{@code POST /api/v1/todos/{id}:read}，TD-008）。
   *
   * @param id 待办 ID
   * @return 更新后的待办详情
   */
  @PostMapping("/todos/{id}:read")
  public ApiResponse<HumanTodoDto> markTodoRead(@PathVariable("id") String id) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(approvalFacade.markTodoRead(principal.userId(), id));
  }

  /**
   * 在任务下发起人工审批（{@code POST /api/v1/tasks/{id}/approvals}，TD-020）。
   *
   * @param taskId 任务 ID
   * @param request 发起审批请求体
   * @return 创建的审批待办
   */
  @PostMapping("/tasks/{id}/approvals")
  public ApiResponse<HumanTodoDto> createTaskApproval(
      @PathVariable("id") String taskId, @RequestBody CreateTaskApprovalRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (request == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求体不能为空");
    }
    var scope = tasks.requireAccess(taskId, principal.userId(), true);
    if (!scope.teamId().equals(request.teamId()))
      throw new BizException(CommonErrorCode.COMMON_4000, "审批与任务不属于同一团队");
    String contentJson =
        buildApprovalContentJson(request.action(), request.scope(), request.reason());
    HumanTodoDto created =
        approvalFacade.createTodo(
            new CreateHumanTodoCommand(
                HumanTodoType.GENERAL_APPROVAL.name(),
                request.title(),
                contentJson,
                request.teamId(),
                request.teamSessionId(),
                taskId,
                TARGET_TYPE_TASK,
                taskId,
                null,
                principal.userId(),
                null,
                request.assigneeUserId(),
                request.escalateToUserId(),
                request.dueAt(),
                null,
                principal.userId()));
    return ApiResponse.ok(created);
  }

  /**
   * 提交绑定产物版本的人工验收（{@code POST /api/v1/tasks/{id}/acceptance-records}，TD-030 / TD-033）。
   *
   * @param taskId 任务 ID
   * @param request 提交验收请求体
   * @return 创建的验收记录
   */
  @PostMapping("/tasks/{id}/acceptance-records")
  public ApiResponse<AcceptanceRecordDto> submitAcceptance(
      @PathVariable("id") String taskId, @RequestBody SubmitAcceptanceRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (request == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求体不能为空");
    }
    if (request.purpose() != null
        && ApprovalFacade.TASK_DELIVERY.equalsIgnoreCase(request.purpose().trim()))
      throw new BizException(CommonErrorCode.COMMON_4000, "请从任务提交成果");
    var scope = tasks.requireAccess(taskId, principal.userId(), true);
    if (!scope.teamId().equals(request.teamId())
        || request.artifactVersionIds() == null
        || request.artifactVersionIds().stream()
            .anyMatch(id -> id == null || !workspace.belongsToRoot(id, scope.rootId())))
      throw new BizException(CommonErrorCode.COMMON_4000, "验收与成果版本不属于本任务");
    String submittedBy =
        (request.submittedByMemberId() == null || request.submittedByMemberId().isBlank())
            ? principal.userId()
            : request.submittedByMemberId();
    AcceptanceRecordDto record =
        approvalFacade.submitAcceptance(
            new SubmitAcceptanceCommand(
                request.teamId(),
                request.teamSessionId(),
                taskId,
                request.taskTitle(),
                request.method(),
                request.purpose(),
                request.round(),
                request.artifactVersionIds(),
                submittedBy,
                request.submitNote(),
                request.acceptorUserId(),
                request.escalateToUserId(),
                request.dueAt(),
                principal.userId()));
    return ApiResponse.ok(record);
  }

  /**
   * 查询指定任务的全部轮次验收记录（{@code GET /api/v1/tasks/{id}/acceptance-records}，TD-037）。
   *
   * @param taskId 任务 ID
   * @return 验收记录列表
   */
  @GetMapping("/tasks/{id}/acceptance-records")
  public ApiResponse<List<AcceptanceRecordDto>> listAcceptanceRecords(
      @PathVariable("id") String taskId) {
    tasks.requireAccess(taskId, currentUserResolver.requireCurrentUser().userId(), false);
    return ApiResponse.ok(approvalFacade.listAcceptanceRecords(taskId));
  }

  private String buildApprovalContentJson(String action, String scope, String reason) {
    Map<String, Object> payload = new LinkedHashMap<>();
    if (action != null && !action.isBlank()) {
      payload.put("action", action.trim());
    }
    if (scope != null && !scope.isBlank()) {
      payload.put("scope", scope.trim());
    }
    if (reason != null && !reason.isBlank()) {
      payload.put("reason", reason.trim());
    }
    try {
      return objectMapper.writeValueAsString(payload);
    } catch (JacksonException ex) {
      throw new BizException(CommonErrorCode.COMMON_5000, "构建审批内容失败");
    }
  }
}
