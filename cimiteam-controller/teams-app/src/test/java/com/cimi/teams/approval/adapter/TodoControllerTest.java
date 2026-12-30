package com.cimi.teams.approval.adapter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.approval.api.AcceptanceRecordDto;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.TodoSummaryDto;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.workspace.api.TaskWorkspaceAccess;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

/** {@link TodoController} REST 接口单元测试。 */
class TodoControllerTest {

  private ApprovalFacade approvalFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    approvalFacade = mock(ApprovalFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    var tasks = mock(TaskWorkspaceAccess.class);
    when(tasks.requireAccess("task-1", "u1", true))
        .thenReturn(new TaskWorkspaceAccess.Scope("team-1", "task-1", "workspace"));
    var workspace = mock(WorkspaceFacade.class);
    when(workspace.belongsToRoot("ver-1", "task-1")).thenReturn(true);
    TodoController controller =
        new TodoController(
            approvalFacade, currentUserResolver, new ObjectMapper(), tasks, workspace);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void deniesUnrelatedTodosAndInvalidTaskScopes() throws Exception {
    var other = mock(HumanTodoDto.class);
    when(other.assigneeUserId()).thenReturn("other-user");
    when(approvalFacade.findTodoById("other")).thenReturn(Optional.of(other));
    mockMvc.perform(get("/api/v1/todos/other")).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/api/v1/tasks/task-1/approvals")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"teamId\":\"team-2\",\"assigneeUserId\":\"u2\",\"title\":\"审批\"}"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            post("/api/v1/tasks/task-1/acceptance-records")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"teamId\":\"team-1\",\"artifactVersionIds\":[\"ver-2\"]}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void listMyTodosAndSummaryEndpointsWork() throws Exception {
    HumanTodoDto todo = sampleTodo("todo-1", "OPEN", null);
    when(approvalFacade.listMyTodos(
            eq("u1"),
            eq("OPEN"),
            eq("PERMISSION_APPROVAL"),
            eq("team-1"),
            eq(false),
            eq(null),
            eq(20)))
        .thenReturn(CursorPageResponse.of(List.of(todo), null, false));
    when(approvalFacade.getMyTodoSummary("u1"))
        .thenReturn(new TodoSummaryDto(3L, 1L, Map.of("PERMISSION_APPROVAL", 2L)));

    mockMvc
        .perform(
            get("/api/v1/me/todos")
                .param("status", "OPEN")
                .param("kind", "PERMISSION_APPROVAL")
                .param("teamId", "team-1")
                .param("overdue", "false")
                .param("limit", "20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.items[0].id").value("todo-1"))
        .andExpect(jsonPath("$.data.items[0].status").value("OPEN"));

    mockMvc
        .perform(get("/api/v1/me/todos/summary"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.open").value(3))
        .andExpect(jsonPath("$.data.overdue").value(1));
  }

  @Test
  void getTodoAndDecideAndErrorMappingsWork() throws Exception {
    HumanTodoDto openTodo = sampleTodo("todo-1", "OPEN", null);
    HumanTodoDto decidedTodo = sampleTodo("todo-1", "DECIDED", "APPROVE");

    when(approvalFacade.findTodoById("todo-1")).thenReturn(Optional.of(openTodo));
    when(approvalFacade.decideTodo(any())).thenReturn(decidedTodo);

    mockMvc
        .perform(get("/api/v1/todos/todo-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("todo-1"));

    mockMvc
        .perform(
            post("/api/v1/todos/todo-1:decide")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"APPROVE\",\"via\":\"WORKBENCH\",\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("DECIDED"))
        .andExpect(jsonPath("$.data.decision").value("APPROVE"));

    // 模拟已作废待办返回 422 TODO_4221
    when(approvalFacade.decideTodo(any()))
        .thenThrow(
            new BizException(
                TeamsErrorCode.TODO_4221, "待办已作废", Map.of("voidReason", "ACTIVATION_ENDED")));

    mockMvc
        .perform(
            post("/api/v1/todos/todo-void:decide")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"ALLOW_ONCE\"}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("TODO_4221"));
  }

  @Test
  void answerReadApprovalAndAcceptanceEndpointsWork() throws Exception {
    HumanTodoDto answered = sampleTodo("todo-q", "DECIDED", "ANSWERED");
    HumanTodoDto readTodo = sampleTodo("todo-q", "OPEN", null);
    AcceptanceRecordDto record =
        new AcceptanceRecordDto(
            "acc-1",
            "team-1",
            "task-1",
            1,
            "DELIVERY",
            "MANUAL",
            "ver-1",
            List.of("ver-1"),
            "hash-1",
            "u1",
            "请验收",
            "PENDING",
            null,
            null,
            null,
            null,
            "todo-acc-1",
            0,
            LocalDateTime.of(2026, 12, 12, 12, 0, 0));

    when(approvalFacade.decideTodo(any())).thenReturn(answered);
    when(approvalFacade.markTodoRead("u1", "todo-q")).thenReturn(readTodo);
    when(approvalFacade.createTodo(any())).thenReturn(sampleTodo("todo-ap", "OPEN", null));
    when(approvalFacade.submitAcceptance(any())).thenReturn(record);
    when(approvalFacade.listAcceptanceRecords("task-1")).thenReturn(List.of(record));

    mockMvc
        .perform(
            post("/api/v1/todos/todo-q:answer")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answer\":\"以财务口径为准\",\"via\":\"IM_CARD\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.decision").value("ANSWERED"));

    mockMvc
        .perform(post("/api/v1/todos/todo-q:read"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("todo-q"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1/approvals")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"teamId\":\"team-1\",\"assigneeUserId\":\"u2\",\"title\":\"上线审批\",\"action\":\"deploy\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("todo-ap"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1/acceptance-records")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"teamId\":\"team-1\",\"artifactVersionIds\":[\"ver-1\"],\"acceptorUserId\":\"u2\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("acc-1"))
        .andExpect(jsonPath("$.data.artifactVersionId").value("ver-1"));

    mockMvc
        .perform(get("/api/v1/tasks/task-1/acceptance-records"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("acc-1"));
  }

  private static HumanTodoDto sampleTodo(String id, String status, String decision) {
    return new HumanTodoDto(
        id,
        "GENERAL_APPROVAL",
        "上线审批",
        "{}",
        "team-1",
        "sess-1",
        "task-1",
        "TASK",
        "task-1",
        0,
        "mem-1",
        null,
        "u1",
        "owner-1",
        LocalDateTime.of(2026, 12, 13, 12, 0, 0),
        false,
        null,
        status,
        decision,
        null,
        decision == null ? null : "u1",
        decision == null ? null : LocalDateTime.of(2026, 12, 12, 12, 5, 0),
        decision == null ? null : "WORKBENCH",
        null,
        null,
        null,
        0,
        LocalDateTime.of(2026, 12, 12, 12, 0, 0));
  }
}
