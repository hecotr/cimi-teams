package com.cimi.teams.task.adapter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.task.api.AllowedActionsDto;
import com.cimi.teams.task.api.SourceMessageDto;
import com.cimi.teams.task.api.TaskActivityDto;
import com.cimi.teams.task.api.TaskDependencyDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskGraphDto;
import com.cimi.teams.task.api.TaskListQuery;
import com.cimi.teams.task.api.TaskSubmitResultDto;
import com.cimi.teams.task.application.TaskApplicationService;
import com.cimi.teams.task.application.TaskDeliveries;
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

/** {@link TaskController} REST 接口与参数/Header 校验单元测试。 */
class TaskControllerTest {

  private TaskApplicationService taskService;
  private final TaskDeliveries deliveries = mock(TaskDeliveries.class);
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    taskService = mock(TaskApplicationService.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    TaskController controller = new TaskController(taskService, currentUserResolver, deliveries);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void shouldHandleBasicCrudGraphLogsAndSourceMessages() throws Exception {
    TaskDto root = sampleTask("task-1", "task-1", null, 0, "READY");
    TaskDto sub = sampleTask("sub-1", "task-1", "task-1", 1, "READY");
    TaskDto updated = sampleTask("task-1", "task-1", null, 0, "READY");
    TaskDto archived = sampleTask("task-1", "task-1", null, 0, "ARCHIVED");
    TaskDependencyDto dep =
        new TaskDependencyDto(
            "dep-1", "task-1", "sub-0", "sub-1", LocalDateTime.of(2026, 12, 12, 12, 0));
    TaskActivityDto activity =
        new TaskActivityDto(
            "act-1",
            "task-1",
            "task-1",
            "CREATE",
            List.of(Map.of("field", "status", "to", "READY")),
            "u1",
            "USER",
            "WEB",
            null,
            LocalDateTime.of(2026, 12, 12, 12, 0));
    SourceMessageDto sourceMsg =
        new SourceMessageDto(
            "msg-1",
            "conv-1",
            10L,
            "mem-1",
            null,
            "RECALLED",
            LocalDateTime.of(2026, 12, 12, 11, 0));

    when(taskService.createTask(any(), any())).thenReturn(root);
    when(taskService.createSubtask(eq("task-1"), any(), any())).thenReturn(sub);
    when(taskService.listVisibleTasks(any(TaskListQuery.class), eq("u1")))
        .thenReturn(List.of(root));
    when(taskService.findTaskById("task-1")).thenReturn(Optional.of(root));
    when(taskService.findTaskById("missing")).thenReturn(Optional.empty());
    when(taskService.getTaskGraph("task-1"))
        .thenReturn(new TaskGraphDto("task-1", List.of(root, sub), List.of(dep)));
    when(taskService.updateTask(eq("task-1"), any())).thenReturn(updated);
    doNothing().when(taskService).deleteTask("sub-1", "u1");
    when(taskService.archiveTask("task-1", 1, "u1")).thenReturn(archived);
    when(taskService.listActivities("task-1")).thenReturn(List.of(activity));
    when(taskService.listSourceMessages("task-1")).thenReturn(List.of(sourceMsg));

    mockMvc
        .perform(
            post("/api/v1/tasks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"teamId\":\"team-1\",\"title\":\"实现任务中心\",\"priority\":\"HIGH\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("task-1"));

    // 缺少必填 title 触发 Bean Validation 400
    mockMvc
        .perform(
            post("/api/v1/tasks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"teamId\":\"team-1\",\"title\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("COMMON_4000"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1/subtasks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"子任务 A\",\"dependsOn\":[\"sub-0\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("sub-1"));

    mockMvc
        .perform(
            get("/api/v1/tasks")
                .param("teamId", "team-1")
                .param("rootOnly", "true")
                .param("status", "READY")
                .param("sort", "priority"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("task-1"));

    mockMvc
        .perform(get("/api/v1/tasks/task-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("task-1"));

    mockMvc
        .perform(get("/api/v1/tasks/missing"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("COMMON_4040"));

    mockMvc
        .perform(get("/api/v1/tasks/task-1/graph"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.rootTaskId").value("task-1"))
        .andExpect(jsonPath("$.data.tasks.length()").value(2))
        .andExpect(jsonPath("$.data.dependencies[0].id").value("dep-1"));

    mockMvc
        .perform(
            patch("/api/v1/tasks/task-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"新标题\",\"priority\":\"URGENT\",\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("task-1"));

    mockMvc.perform(delete("/api/v1/tasks/sub-1")).andExpect(status().isOk());
    verify(taskService).deleteTask("sub-1", "u1");

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:archive")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":1}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("ARCHIVED"));

    mockMvc
        .perform(get("/api/v1/tasks/task-1/change-logs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].operation").value("CREATE"));

    mockMvc
        .perform(get("/api/v1/tasks/task-1/source-messages"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].status").value("RECALLED"));
  }

  @Test
  void shouldHandleAssignmentClaimDependenciesAndErrorMappings() throws Exception {
    TaskDto assigned = sampleTask("task-1", "task-1", null, 0, "READY");
    TaskDto claimed = sampleTask("task-1", "task-1", null, 0, "IN_PROGRESS");
    TaskDependencyDto dep =
        new TaskDependencyDto(
            "dep-1", "task-1", "sub-a", "sub-b", LocalDateTime.of(2026, 12, 12, 12, 0));

    when(taskService.assignTask("task-1", "mem-agent", 0, "u1")).thenReturn(assigned);
    when(taskService.claimTask("task-1", "u1", 0)).thenReturn(claimed);
    when(taskService.claimTask("task-conflict", "u1", 0))
        .thenThrow(new BizException(TeamsErrorCode.TASK_4091, "任务已被其他成员认领"));
    when(taskService.unclaimTask("task-1", "u1", 1)).thenReturn(assigned);
    when(taskService.changeBusinessOwner("task-1", "mem-owner", 1, "u1")).thenReturn(assigned);
    when(taskService.changeAcceptor("task-1", "mem-acc", 1, "u1")).thenReturn(assigned);
    when(taskService.addDependency("sub-b", "sub-a", "u1")).thenReturn(dep);
    when(taskService.addDependency("sub-a", "sub-b", "u1"))
        .thenThrow(new BizException(TeamsErrorCode.TASK_4221, "添加依赖将形成循环依赖"));
    doNothing().when(taskService).removeDependency("sub-b", "dep-1", "u1");

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:assign")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"assigneeMemberId\":\"mem-agent\",\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("task-1"));

    // assign 缺少 assigneeMemberId -> 400
    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:assign")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"assigneeMemberId\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("COMMON_4000"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:claim")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-conflict:claim")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TASK_4091"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:unclaim")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":1}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:changeOwner")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessOwnerMemberId\":\"mem-owner\",\"expectedVersion\":1}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:changeAcceptor")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"acceptorMemberId\":\"mem-acc\",\"expectedVersion\":1}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/v1/tasks/sub-b/dependencies")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"upstreamTaskId\":\"sub-a\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("dep-1"));

    mockMvc
        .perform(
            post("/api/v1/tasks/sub-a/dependencies")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"upstreamTaskId\":\"sub-b\"}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("TASK_4221"));

    mockMvc.perform(delete("/api/v1/tasks/sub-b/dependencies/dep-1")).andExpect(status().isOk());
    verify(taskService).removeDependency("sub-b", "dep-1", "u1");
  }

  @Test
  void shouldHandleStateTransitionsAndAllowedActions() throws Exception {
    TaskDto inProgress = sampleTask("task-1", "task-1", null, 0, "IN_PROGRESS");
    TaskDto blocked = sampleTask("task-1", "task-1", null, 0, "BLOCKED");
    TaskDto completed = sampleTask("task-1", "task-1", null, 0, "COMPLETED");
    TaskDto paused = sampleTask("task-1", "task-1", null, 0, "PAUSED");
    TaskDto cancelled = sampleTask("task-1", "task-1", null, 0, "CANCELLED");

    when(taskService.startTask("task-1", 0, "u1")).thenReturn(inProgress);
    when(taskService.startTask("task-blocked-up", null, "u1"))
        .thenThrow(new BizException(TeamsErrorCode.TASK_4222, "前置依赖未完成，不能开始任务"));
    when(taskService.blockTask("task-1", "等待评审", 1, "u1")).thenReturn(blocked);
    when(taskService.unblockTask("task-1", 2, "u1")).thenReturn(inProgress);
    when(deliveries.submit(eq("task-1"), any()))
        .thenReturn(new TaskSubmitResultDto(completed, List.of("ver-1"), "已提交", null));
    when(taskService.pauseTask("task-1", "人工介入", 3, "u1")).thenReturn(paused);
    when(taskService.resumeTask("task-1", 4, "u1")).thenReturn(inProgress);
    when(taskService.cancelTask("task-1", "需求取消", 5, "u1")).thenReturn(cancelled);
    when(taskService.failTask("task-1", "不可恢复异常", 6, "u1")).thenReturn(cancelled);
    when(taskService.getAllowedActions("task-1"))
        .thenReturn(new AllowedActionsDto("task-1", "IN_PROGRESS", List.of("SUBMIT", "BLOCK")));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));

    mockMvc
        .perform(post("/api/v1/tasks/task-blocked-up:start"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("TASK_4222"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:block")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"等待评审\",\"expectedVersion\":1}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("BLOCKED"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:unblock")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:submit")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"artifactVersionIds\":[\"ver-1\"],\"note\":\"已提交\",\"expectedVersion\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.task.status").value("COMPLETED"))
        .andExpect(jsonPath("$.data.artifactVersionIds[0]").value("ver-1"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:pause")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"人工介入\",\"expectedVersion\":3}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("PAUSED"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":4}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:cancel")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"需求取消\",\"expectedVersion\":5}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("CANCELLED"));

    mockMvc
        .perform(
            post("/api/v1/tasks/task-1:fail")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"不可恢复异常\",\"expectedVersion\":6}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("CANCELLED"));

    mockMvc
        .perform(get("/api/v1/tasks/task-1/allowed-actions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
        .andExpect(jsonPath("$.data.allowedActions[0]").value("SUBMIT"));
  }

  @Test
  void shouldValidateIdempotencyKeyHeaderAndBodyOnMessageToTask() throws Exception {
    TaskDto created = sampleTask("task-msg-1", "task-msg-1", null, 0, "READY");
    when(taskService.createTaskFromMessage(any(), eq("idem-key-001"), eq("u1")))
        .thenReturn(created);

    String validBody =
        """
        {
          "conversationId": "conv-1",
          "messageIds": ["msg-1", "msg-2"],
          "fileIds": ["file-1"],
          "task": {
            "teamId": "team-1",
            "title": "接口改为分页",
            "priority": "HIGH"
          }
        }
        """;

    // 正常携带 Idempotency-Key 请求头成功
    mockMvc
        .perform(
            post("/api/v1/messages:toTask")
                .header(TaskController.IDEMPOTENCY_KEY_HEADER, "idem-key-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("task-msg-1"));

    // 缺少 Idempotency-Key 请求头 -> 400 COMMON_4000（R12）
    mockMvc
        .perform(
            post("/api/v1/messages:toTask")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("COMMON_4000"));

    // Idempotency-Key 超过 128 字符 -> 400 COMMON_4000
    String overlongKey = "k".repeat(129);
    mockMvc
        .perform(
            post("/api/v1/messages:toTask")
                .header(TaskController.IDEMPOTENCY_KEY_HEADER, overlongKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("COMMON_4000"));

    // messageIds 为空 -> Bean Validation 400
    mockMvc
        .perform(
            post("/api/v1/messages:toTask")
                .header(TaskController.IDEMPOTENCY_KEY_HEADER, "idem-key-002")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"conversationId\":\"conv-1\",\"messageIds\":[],\"task\":{\"teamId\":\"team-1\",\"title\":\"测试\"}}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("COMMON_4000"));

    verify(taskService, never()).createTaskFromMessage(any(), eq("idem-key-002"), any());
  }

  private static TaskDto sampleTask(
      String id, String rootId, String parentId, int depth, String status) {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0);
    return new TaskDto(
        id,
        "team-1",
        "sess-1",
        rootId,
        parentId,
        depth,
        "任务标题",
        "任务描述",
        "完成条件",
        status,
        "PAUSED".equals(status),
        "PAUSED".equals(status) ? now : null,
        "PAUSED".equals(status) ? "人工介入" : null,
        "BLOCKED".equals(status) ? "等待评审" : null,
        "CANCELLED".equals(status) ? "需求取消" : null,
        "HIGH",
        "mem-creator",
        "mem-owner",
        "mem-assignee",
        "mem-acceptor",
        "MANUAL",
        now.plusDays(1),
        now,
        "COMPLETED".equals(status) ? now : null,
        1,
        "conv-task-1",
        "ws-task-1",
        null,
        List.of(),
        "ARCHIVED".equals(status),
        "ARCHIVED".equals(status) ? now : null,
        0,
        now,
        now);
  }
}
