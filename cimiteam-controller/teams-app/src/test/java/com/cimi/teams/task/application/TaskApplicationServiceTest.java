package com.cimi.teams.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.CreateTaskThreadCommand;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.LinkMessageToTaskCommand;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.SendSystemOrCardCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.data.idempotency.IdempotencyCheckResult;
import com.cimi.teams.platform.data.idempotency.IdempotencyRecordEntity;
import com.cimi.teams.platform.data.idempotency.IdempotencyService;
import com.cimi.teams.task.api.CreateSubtaskCommand;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.CreateTaskFromMessageCommand;
import com.cimi.teams.task.api.SourceMessageDto;
import com.cimi.teams.task.api.SubmitTaskCommand;
import com.cimi.teams.task.api.TaskArchivedEvent;
import com.cimi.teams.task.api.TaskAssignedEvent;
import com.cimi.teams.task.api.TaskCancelledEvent;
import com.cimi.teams.task.api.TaskCreatedEvent;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskPausedEvent;
import com.cimi.teams.task.api.TaskResumedEvent;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.task.api.TaskSubmitResultDto;
import com.cimi.teams.task.domain.TaskStatus;
import com.cimi.teams.task.infrastructure.TaskActivityEntity;
import com.cimi.teams.task.infrastructure.TaskActivityMapper;
import com.cimi.teams.task.infrastructure.TaskDependencyEntity;
import com.cimi.teams.task.infrastructure.TaskDependencyMapper;
import com.cimi.teams.task.infrastructure.TaskEntity;
import com.cimi.teams.task.infrastructure.TaskMapper;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.ObjectMapper;

/** {@link TaskApplicationService} 核心用例单元测试。 */
@ExtendWith(MockitoExtension.class)
class TaskApplicationServiceTest {

  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-12T06:00:00Z"), ZoneId.of("Asia/Shanghai"));

  @Mock private TaskMapper taskMapper;
  @Mock private TaskDependencyMapper dependencyMapper;
  @Mock private TaskActivityMapper activityMapper;
  @Mock private OrgFacade orgFacade;
  @Mock private ImFacade imFacade;
  @Mock private WorkspaceFacade workspaceFacade;
  @Mock private IdempotencyService idempotencyService;
  @Mock private ApplicationEventPublisher eventPublisher;

  private ObjectMapper objectMapper;
  private TaskApplicationService service;

  @BeforeEach
  void setUp() {
    objectMapper = new ObjectMapper();
    var autonomy = org.mockito.Mockito.mock(TaskAutonomy.class);
    org.mockito.Mockito.lenient()
        .when(autonomy.creation(any(), any(), any(), any(), any()))
        .thenReturn(
            new TaskAutonomy.Creation(
                "v1", new com.cimi.teams.definition.api.TaskDefaults(null, "SELF")));
    service =
        new TaskApplicationService(
            autonomy,
            taskMapper,
            dependencyMapper,
            activityMapper,
            orgFacade,
            imFacade,
            workspaceFacade,
            idempotencyService,
            eventPublisher,
            objectMapper,
            FIXED_CLOCK);
  }

  @Test
  void shouldCreateRootTaskWithTaskThreadAndWorkspaceAndPublishEvents() {
    TeamMemberDto human = sampleMember("mem-1", "team-1", "HUMAN", "user-1");
    TeamMemberDto agent = sampleMember("mem-agent", "team-1", "AGENT", null);
    when(orgFacade.requireActiveTeam("team-1")).thenReturn(sampleTeam("team-1"));
    when(orgFacade.findHumanMember("team-1", "user-1")).thenReturn(Optional.of(human));
    when(orgFacade.findMemberById("team-1", "mem-agent")).thenReturn(Optional.of(agent));
    when(imFacade.createTaskThread(any(CreateTaskThreadCommand.class)))
        .thenReturn(sampleConversation("conv-task-1", "team-1"));
    when(workspaceFacade.ensureTaskWorkspace(eq("team-1"), anyString(), eq("user-1")))
        .thenReturn(sampleWorkspace("ws-task-1", "team-1"));

    CreateTaskCommand cmd =
        new CreateTaskCommand(
            "team-1",
            "sess-1",
            "实现任务中心",
            "详细描述",
            "测试全部通过",
            null,
            "mem-agent",
            null,
            "MANUAL",
            "HIGH",
            null,
            true,
            "user-1");

    TaskDto created = service.createTask(cmd);

    assertThat(created.teamId()).isEqualTo("team-1");
    assertThat(created.rootId()).isEqualTo(created.id());
    assertThat(created.parentId()).isNull();
    assertThat(created.depth()).isZero();
    assertThat(created.status()).isEqualTo(TaskStatus.IN_PROGRESS.name());
    assertThat(created.conversationId()).isEqualTo("conv-task-1");
    assertThat(created.workspaceId()).isEqualTo("ws-task-1");

    verify(imFacade).createTaskThread(any(CreateTaskThreadCommand.class));
    verify(workspaceFacade).ensureTaskWorkspace(eq("team-1"), eq(created.id()), eq("user-1"));
    verify(taskMapper).insert(any(TaskEntity.class));
    verify(activityMapper).insert(any(TaskActivityEntity.class));

    ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, times(2)).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getAllValues())
        .anySatisfy(e -> assertThat(e).isInstanceOf(TaskCreatedEvent.class))
        .anySatisfy(
            e -> {
              assertThat(e).isInstanceOf(TaskAssignedEvent.class);
              TaskAssignedEvent assigned = (TaskAssignedEvent) e;
              assertThat(assigned.assigneeMemberId()).isEqualTo("mem-agent");
              assertThat(assigned.assigneeType()).isEqualTo("AGENT");
            });
  }

  @Test
  void shouldCreateSubtaskBlockedWhenDependsOnIncompleteUpstream() {
    TaskEntity root = sampleTask("root-1", "root-1", null, 0, TaskStatus.IN_PROGRESS);
    TaskEntity upstream = sampleTask("sub-up", "root-1", "root-1", 1, TaskStatus.READY);

    when(taskMapper.selectById("root-1")).thenReturn(root);
    when(orgFacade.findHumanMember("team-1", "user-1"))
        .thenReturn(Optional.of(sampleMember("mem-1", "team-1", "HUMAN", "user-1")));
    when(taskMapper.selectList(any())).thenReturn(List.of(root, upstream));
    when(dependencyMapper.selectList(any())).thenReturn(List.of());

    CreateSubtaskCommand cmd =
        new CreateSubtaskCommand(
            "子任务 B",
            "依赖子任务 A",
            null,
            null,
            null,
            "SELF",
            "MEDIUM",
            null,
            List.of("sub-up"),
            "user-1");

    TaskDto subtask = service.createSubtask("root-1", cmd);

    assertThat(subtask.parentId()).isEqualTo("root-1");
    assertThat(subtask.rootId()).isEqualTo("root-1");
    assertThat(subtask.depth()).isEqualTo(1);
    assertThat(subtask.status()).isEqualTo(TaskStatus.BLOCKED.name());
    verify(dependencyMapper).insert(any(TaskDependencyEntity.class));
  }

  @Test
  void shouldThrowTask4091WhenCasClaimConflicts() {
    TaskEntity task = sampleTask("task-1", "task-1", null, 0, TaskStatus.READY);
    when(taskMapper.selectById("task-1")).thenReturn(task);
    when(orgFacade.findMemberById("team-1", "mem-2"))
        .thenReturn(Optional.of(sampleMember("mem-2", "team-1", "HUMAN", "user-2")));
    when(taskMapper.casClaimTask("task-1", "mem-2", "mem-2")).thenReturn(0);

    assertThatThrownBy(() -> service.claimTask("task-1", "mem-2", 0))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4091));
  }

  @Test
  void shouldClaimTaskAtomicallyAndPublishEventsWhenCasSucceeds() {
    TaskEntity before = sampleTask("task-1", "task-1", null, 0, TaskStatus.READY);
    TaskEntity after = sampleTask("task-1", "task-1", null, 0, TaskStatus.IN_PROGRESS);
    after.setAssigneeMemberId("mem-2");
    after.setVersion(1);

    when(taskMapper.selectById("task-1")).thenReturn(before, after);
    when(orgFacade.findMemberById("team-1", "mem-2"))
        .thenReturn(Optional.of(sampleMember("mem-2", "team-1", "HUMAN", "user-2")));
    when(taskMapper.casClaimTask("task-1", "mem-2", "mem-2")).thenReturn(1);

    TaskDto claimed = service.claimTask("task-1", "mem-2", 0);

    assertThat(claimed.assigneeMemberId()).isEqualTo("mem-2");
    assertThat(claimed.status()).isEqualTo(TaskStatus.IN_PROGRESS.name());
    verify(eventPublisher, times(2)).publishEvent(any(Object.class));
  }

  @Test
  void shouldRejectCyclicDependencyWithTask4221() {
    TaskEntity taskA = sampleTask("A", "root-1", "root-1", 1, TaskStatus.READY);
    TaskEntity taskB = sampleTask("B", "root-1", "root-1", 1, TaskStatus.READY);
    TaskDependencyEntity existing = sampleDependency("dep-1", "root-1", "A", "B");

    when(taskMapper.selectById("A")).thenReturn(taskA);
    when(taskMapper.selectById("B")).thenReturn(taskB);
    when(dependencyMapper.selectList(any())).thenReturn(List.of(existing));

    assertThatThrownBy(() -> service.addDependency("A", "B", "user-1"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4221));

    verify(dependencyMapper, never()).insert(any(TaskDependencyEntity.class));
  }

  @Test
  void shouldAutoUnlockBlockedDownstreamWhenUpstreamCompletes() {
    TaskEntity upstream = sampleTask("A", "root-1", "root-1", 1, TaskStatus.IN_PROGRESS);
    upstream.setAcceptanceMode("SELF");
    TaskEntity downstream = sampleTask("B", "root-1", "root-1", 1, TaskStatus.BLOCKED);
    downstream.setBlockedReason("等待前置任务完成");
    TaskDependencyEntity edge = sampleDependency("dep-1", "root-1", "A", "B");

    when(taskMapper.selectById("A")).thenReturn(upstream);
    when(taskMapper.updateById(any(TaskEntity.class))).thenReturn(1);
    when(dependencyMapper.selectList(any())).thenReturn(List.of(edge));
    when(taskMapper.selectList(any())).thenReturn(List.of(upstream, downstream));

    TaskSubmitResultDto result =
        service.submitTask("A", new SubmitTaskCommand(List.of(), "完成 A", 0, "user-1"));

    assertThat(result.task().status()).isEqualTo(TaskStatus.COMPLETED.name());
    assertThat(downstream.getStatus()).isEqualTo(TaskStatus.READY.name());
    assertThat(downstream.getBlockedReason()).isNull();

    ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, atLeastOnce()).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getAllValues())
        .anySatisfy(
            e -> {
              assertThat(e).isInstanceOf(TaskStatusChangedEvent.class);
              TaskStatusChangedEvent ev = (TaskStatusChangedEvent) e;
              assertThat(ev.taskId()).isEqualTo("B");
              assertThat(ev.fromStatus()).isEqualTo(TaskStatus.BLOCKED.name());
              assertThat(ev.toStatus()).isEqualTo(TaskStatus.READY.name());
            });
  }

  @Test
  void shouldPublishPausedResumedAndCancelledEventsAndSupportR27FenceCheck() {
    TaskEntity root = sampleTask("root-1", "root-1", null, 0, TaskStatus.IN_PROGRESS);
    TaskEntity child = sampleTask("child-1", "root-1", "root-1", 1, TaskStatus.READY);

    when(taskMapper.selectById("root-1")).thenReturn(root);
    when(taskMapper.selectById("child-1")).thenReturn(child);
    when(taskMapper.updateById(any(TaskEntity.class))).thenReturn(1);

    // Pause root
    TaskDto paused = service.pauseTask("root-1", "人工介入", 0, "user-1");
    assertThat(paused.status()).isEqualTo(TaskStatus.PAUSED.name());
    assertThat(paused.paused()).isTrue();
    // 子任务也受根任务暂停围栏拦截（R27）
    assertThat(service.isTaskPausedOrCancelled("root-1")).isTrue();
    assertThat(service.isTaskPausedOrCancelled("child-1")).isTrue();

    // Resume root
    when(dependencyMapper.selectList(any())).thenReturn(List.of());
    TaskDto resumed = service.resumeTask("root-1", 0, "user-1");
    assertThat(resumed.status()).isEqualTo(TaskStatus.IN_PROGRESS.name());
    assertThat(resumed.paused()).isFalse();
    assertThat(service.isTaskPausedOrCancelled("root-1")).isFalse();

    // Cancel root cascades to child
    when(taskMapper.selectList(any())).thenReturn(List.of(root, child));
    TaskDto cancelled = service.cancelTask("root-1", "需求取消", 0, "user-1");
    assertThat(cancelled.status()).isEqualTo(TaskStatus.CANCELLED.name());
    assertThat(child.getStatus()).isEqualTo(TaskStatus.CANCELLED.name());

    ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, atLeastOnce()).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getAllValues())
        .anySatisfy(e -> assertThat(e).isInstanceOf(TaskPausedEvent.class))
        .anySatisfy(e -> assertThat(e).isInstanceOf(TaskResumedEvent.class))
        .anySatisfy(
            e -> {
              assertThat(e).isInstanceOf(TaskCancelledEvent.class);
              TaskCancelledEvent ev = (TaskCancelledEvent) e;
              assertThat(ev.cancelledSubtaskIds()).containsExactly("child-1");
            });
  }

  @Test
  void shouldCreateTaskFromMessageWithIdempotencyAndSourceAndCardLinks() {
    when(orgFacade.requireActiveTeam("team-1")).thenReturn(sampleTeam("team-1"));
    when(orgFacade.findHumanMember("team-1", "user-1"))
        .thenReturn(Optional.of(sampleMember("mem-1", "team-1", "HUMAN", "user-1")));
    when(imFacade.createTaskThread(any(CreateTaskThreadCommand.class)))
        .thenReturn(sampleConversation("conv-task-1", "team-1"));
    when(workspaceFacade.ensureTaskWorkspace(eq("team-1"), anyString(), eq("user-1")))
        .thenReturn(sampleWorkspace("ws-task-1", "team-1"));
    when(imFacade.sendSystemOrCardMessage(any(SendSystemOrCardCommand.class)))
        .thenReturn(sampleMessage("msg-card-1", "conv-src-1", "NORMAL", "卡片"));

    IdempotencyRecordEntity record = new IdempotencyRecordEntity();
    when(idempotencyService.checkAndAcquire(eq("idem-key-1"), eq("user-1"), anyString()))
        .thenReturn(IdempotencyCheckResult.acquired(record));

    CreateTaskFromMessageCommand cmd =
        new CreateTaskFromMessageCommand(
            "conv-src-1",
            List.of("msg-1", "msg-2"),
            List.of("file-1"),
            new CreateTaskCommand(
                "team-1", null, "接口改为分页", "从讨论转任务", null, null, null, null, "SELF", "HIGH", null,
                false, "user-1"));

    TaskDto created = service.createTaskFromMessage(cmd, "idem-key-1", "user-1");

    assertThat(created.title()).isEqualTo("接口改为分页");
    assertThat(created.sourceConversationId()).isEqualTo("conv-src-1");
    assertThat(created.sourceMessageIds()).containsExactly("msg-1", "msg-2");

    // 校验写了 2 条 SOURCE 关联 + 1 条 CARD 关联
    ArgumentCaptor<LinkMessageToTaskCommand> linkCaptor =
        ArgumentCaptor.forClass(LinkMessageToTaskCommand.class);
    verify(imFacade, times(3)).linkMessageToTask(linkCaptor.capture());
    assertThat(linkCaptor.getAllValues())
        .extracting(LinkMessageToTaskCommand::linkType)
        .containsExactly("SOURCE", "SOURCE", "CARD");

    verify(imFacade).sendSystemOrCardMessage(any(SendSystemOrCardCommand.class));
    verify(idempotencyService).complete(eq("idem-key-1"), eq("user-1"), eq(200), anyString());

    // 幂等重放：直接返回快照，不再重复创建
    IdempotencyRecordEntity replayRecord = new IdempotencyRecordEntity();
    replayRecord.setResponseBody(objectMapper.writeValueAsString(created));
    when(idempotencyService.checkAndAcquire(eq("idem-key-1"), eq("user-1"), anyString()))
        .thenReturn(IdempotencyCheckResult.replay(replayRecord));

    TaskDto replayed = service.createTaskFromMessage(cmd, "idem-key-1", "user-1");
    assertThat(replayed.id()).isEqualTo(created.id());
    verify(taskMapper, times(1)).insert(any(TaskEntity.class));
  }

  @Test
  void shouldRejectCreateTaskFromMessageWhenIdempotencyKeyMissing() {
    CreateTaskFromMessageCommand cmd =
        new CreateTaskFromMessageCommand(
            "conv-src-1",
            List.of("msg-1"),
            List.of(),
            new CreateTaskCommand(
                "team-1", null, "标题", null, null, null, null, null, "SELF", "MEDIUM", null, false,
                "user-1"));

    assertThatThrownBy(() -> service.createTaskFromMessage(cmd, "  ", "user-1"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));
  }

  @Test
  void shouldReturnRecalledStatusForRecalledSourceMessage() {
    TaskEntity task = sampleTask("task-1", "task-1", null, 0, TaskStatus.READY);
    task.setSourceConversationId("conv-src-1");
    task.setSourceMessageIdsJson("[\"msg-normal\",\"msg-recalled\"]");

    when(taskMapper.selectById("task-1")).thenReturn(task);
    MessageDto normalMsg = sampleMessage("msg-normal", "conv-src-1", "NORMAL", "正常消息");
    MessageDto recalledMsg = sampleMessage("msg-recalled", "conv-src-1", "RECALLED", "已撤回");
    when(imFacade.readMessagesAfterSeq(eq("conv-src-1"), anyLong(), anyInt(), eq(false)))
        .thenReturn(new MessagePageDto(List.of(normalMsg, recalledMsg), 2L, false, 2L));

    List<SourceMessageDto> sources = service.listSourceMessages("task-1");

    assertThat(sources).hasSize(2);
    assertThat(sources.get(0).status()).isEqualTo("NORMAL");
    assertThat(sources.get(0).contentText()).isEqualTo("正常消息");
    assertThat(sources.get(1).status()).isEqualTo("RECALLED");
    assertThat(sources.get(1).contentText()).isNull();
  }

  @Test
  void shouldArchiveTerminalRootTaskAndPublishArchivedEvent() {
    TaskEntity root = sampleTask("root-1", "root-1", null, 0, TaskStatus.COMPLETED);
    root.setConversationId("conv-task-1");
    root.setWorkspaceId("ws-task-1");

    when(taskMapper.selectById("root-1")).thenReturn(root);
    when(taskMapper.updateById(any(TaskEntity.class))).thenReturn(1);

    TaskDto archived = service.archiveTask("root-1", 0, "user-1");

    assertThat(archived.status()).isEqualTo(TaskStatus.ARCHIVED.name());
    assertThat(archived.archived()).isTrue();
    verify(imFacade).sendSystemOrCardMessage(any(SendSystemOrCardCommand.class));

    ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, atLeastOnce()).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getAllValues())
        .anySatisfy(e -> assertThat(e).isInstanceOf(TaskArchivedEvent.class));
  }

  @Test
  void restrictsTaskReadsAndUpdatesToTeamMembers() {
    var task = sampleTask("task-1", "task-1", null, 0, TaskStatus.IN_PROGRESS);
    when(taskMapper.selectById("task-1")).thenReturn(task);
    assertThatThrownBy(() -> service.requireAccess("task-1", "other", false))
        .isInstanceOf(BizException.class);
    var observer =
        new TeamMemberDto(
            "m",
            "team-1",
            "HUMAN",
            "reader",
            null,
            "Reader",
            "OBSERVER",
            false,
            null,
            "ACTIVE",
            LocalDateTime.now(),
            null,
            0);
    when(orgFacade.findHumanMember("team-1", "reader")).thenReturn(Optional.of(observer));
    service.requireAccess("task-1", "reader", false);
    assertThatThrownBy(() -> service.requireAccess("task-1", "reader", true))
        .isInstanceOf(BizException.class);
    assertThat(service.listVisibleTasks(null, "other")).isEmpty();
  }

  @Test
  void replaysSubtaskCreationWithoutDuplicatingWork() {
    var task = sampleTask("root", "root", null, 0, TaskStatus.IN_PROGRESS);
    when(taskMapper.selectById("root")).thenReturn(task);
    when(orgFacade.findHumanMember("team-1", "user-1"))
        .thenReturn(Optional.of(sampleMember("mem-1", "team-1", "HUMAN", "user-1")));
    var request =
        new CreateSubtaskCommand(
            "Task", null, null, null, null, "SELF", "HIGH", null, List.of(), "user-1");
    var record = new IdempotencyRecordEntity();
    when(idempotencyService.checkAndAcquire(eq("attempt-1"), eq("user-1"), anyString()))
        .thenReturn(IdempotencyCheckResult.acquired(record))
        .thenReturn(IdempotencyCheckResult.replay(record));
    var first = service.createSubtask("root", request, "attempt-1");
    var body = ArgumentCaptor.forClass(String.class);
    verify(idempotencyService).complete(eq("attempt-1"), eq("user-1"), eq(200), body.capture());
    record.setResponseBody(body.getValue());
    assertThat(service.createSubtask("root", request, "attempt-1")).isEqualTo(first);
    verify(taskMapper).insert(any(TaskEntity.class));
  }

  @Test
  void shouldRequireArtifactVersionsOnManualSubmit() {
    TaskEntity task = sampleTask("task-1", "task-1", null, 0, TaskStatus.IN_PROGRESS);
    task.setAcceptanceMode("MANUAL");
    when(taskMapper.selectById("task-1")).thenReturn(task);

    assertThatThrownBy(
            () -> service.submitTask("task-1", new SubmitTaskCommand(List.of(), "提交", 0, "user-1")))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4224));
  }

  private static TaskEntity sampleTask(
      String id, String rootId, String parentId, int depth, TaskStatus status) {
    TaskEntity entity = new TaskEntity();
    entity.setId(id);
    entity.setTeamId("team-1");
    entity.setRootId(rootId);
    entity.setParentId(parentId);
    entity.setDepth(depth);
    entity.setTitle("任务-" + id);
    entity.setStatus(status.name());
    entity.setPriority("MEDIUM");
    entity.setAcceptanceMode("SELF");
    entity.setPaused(false);
    entity.setArchived(false);
    entity.setCurrentRound(1);
    entity.setVersion(0);
    entity.setConversationId("conv-task-1");
    entity.setWorkspaceId("ws-task-1");
    return entity;
  }

  private static TaskDependencyEntity sampleDependency(
      String id, String rootId, String upstreamId, String downstreamId) {
    TaskDependencyEntity dep = new TaskDependencyEntity();
    dep.setId(id);
    dep.setRootId(rootId);
    dep.setUpstreamTaskId(upstreamId);
    dep.setDownstreamTaskId(downstreamId);
    return dep;
  }

  private static TeamSummaryDto sampleTeam(String teamId) {
    return new TeamSummaryDto(
        teamId,
        "proj-1",
        "研发团队",
        null,
        null,
        "ACTIVE",
        "user-1",
        "ver-1",
        null,
        "conv-default",
        false,
        null,
        0,
        2,
        LocalDateTime.now(),
        LocalDateTime.now());
  }

  private static TeamMemberDto sampleMember(
      String memberId, String teamId, String type, String userId) {
    return new TeamMemberDto(
        memberId,
        teamId,
        type,
        userId,
        "AGENT".equals(type) ? "agent-def-1" : null,
        "成员-" + memberId,
        "MEMBER",
        false,
        null,
        "ACTIVE",
        LocalDateTime.now(),
        null,
        0);
  }

  private static ConversationDto sampleConversation(String id, String teamId) {
    return new ConversationDto(
        id,
        teamId,
        "sess-1",
        "TASK_THREAD",
        "任务会话",
        null,
        false,
        "ACTIVE",
        "LEADER_MANAGED",
        true,
        "ALL",
        0L,
        null,
        null,
        null,
        null,
        0,
        0,
        false,
        0,
        false);
  }

  private static WorkspaceDto sampleWorkspace(String id, String teamId) {
    return new WorkspaceDto(
        id,
        "TASK",
        teamId,
        "task-1",
        "/teams/" + teamId + "/tasks/task-1",
        "ACTIVE",
        null,
        LocalDateTime.now());
  }

  private static MessageDto sampleMessage(
      String id, String convId, String status, String contentText) {
    return new MessageDto(
        id,
        convId,
        1L,
        "mem-1",
        "HUMAN",
        "TEXT",
        "NORMAL",
        "CONVERSATION",
        true,
        Map.of("text", contentText),
        contentText,
        null,
        null,
        null,
        null,
        0,
        null,
        null,
        null,
        false,
        status,
        null,
        null,
        List.of(),
        LocalDateTime.now());
  }
}
