package com.cimi.teams.guard.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.guard.api.GuardCheckCommand;
import com.cimi.teams.guard.api.GuardCheckResultDto;
import com.cimi.teams.guard.api.GuardEventDto;
import com.cimi.teams.guard.api.GuardViolatedEvent;
import com.cimi.teams.guard.domain.GuardViolationType;
import com.cimi.teams.guard.infrastructure.GuardEventEntity;
import com.cimi.teams.guard.infrastructure.GuardEventMapper;
import com.cimi.teams.guard.infrastructure.PingPongCounterStore;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.task.api.TaskFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;

/** {@link GuardApplicationService} 单元测试（R25 / R27 / AG-044 / 并发准入）。 */
class GuardApplicationServiceTest {

  private DefinitionFacade definitionFacade;
  private TaskFacade taskFacade;
  private ApprovalFacade approvalFacade;
  private OrgFacade orgFacade;
  private GuardEventMapper guardEventMapper;
  private PingPongCounterStore pingPongCounterStore;
  private ApplicationEventPublisher eventPublisher;
  private GuardApplicationService service;

  @BeforeEach
  void setUp() {
    definitionFacade = mock(DefinitionFacade.class);
    taskFacade = mock(TaskFacade.class);
    approvalFacade = mock(ApprovalFacade.class);
    orgFacade = mock(OrgFacade.class);
    guardEventMapper = mock(GuardEventMapper.class);
    pingPongCounterStore = mock(PingPongCounterStore.class);
    eventPublisher = mock(ApplicationEventPublisher.class);

    when(definitionFacade.getEffectiveGuardPolicy("team-1"))
        .thenReturn(new GuardPolicyDto(6, 4, 600, 4, 2000L));
    when(orgFacade.findTeamById("team-1")).thenReturn(Optional.of(sampleTeam("team-1", "owner-1")));
    when(taskFacade.isTaskPausedOrCancelled(anyString())).thenReturn(false);
    when(pingPongCounterStore.incrementAndGet(anyString(), anyString(), anyInt())).thenReturn(1L);

    service =
        new GuardApplicationService(
            mock(com.cimi.teams.session.api.SessionFacade.class),
            definitionFacade,
            taskFacade,
            approvalFacade,
            orgFacade,
            guardEventMapper,
            pingPongCounterStore,
            eventPublisher,
            JsonMapper.builder().build());
  }

  @Test
  void checkWakeupAdmissionAllowsNormalRequest() {
    GuardCheckCommand cmd =
        new GuardCheckCommand(
            "team-1", "sess-1", "conv-1", "task-1", "msg-1", "m-human", List.of("m-agent-1"), 0, 1);

    GuardCheckResultDto result = service.checkWakeupAdmission(cmd);

    assertThat(result.allowed()).isTrue();
    assertThat(result.violationType()).isNull();
    assertThat(result.todoId()).isNull();
    verify(guardEventMapper, never()).insert(any(GuardEventEntity.class));
    verify(approvalFacade, never()).createTodo(any());
  }

  @Test
  void checkWakeupAdmissionRejectsPausedOrCancelledTaskOnChainedWakeupR27() {
    when(taskFacade.isTaskPausedOrCancelled("task-paused")).thenReturn(true);

    GuardCheckCommand cmd =
        new GuardCheckCommand(
            "team-1",
            "sess-1",
            "conv-1",
            "task-paused",
            "msg-2",
            "m-agent-1",
            List.of("m-agent-2"),
            2,
            1);

    GuardCheckResultDto result = service.checkWakeupAdmission(cmd);

    assertThat(result.allowed()).isFalse();
    assertThat(result.violationType())
        .isEqualTo(GuardViolationType.TASK_PAUSED_OR_CANCELLED.name());
    assertThat(result.todoId()).isNull();

    ArgumentCaptor<GuardEventEntity> entityCaptor = ArgumentCaptor.forClass(GuardEventEntity.class);
    verify(guardEventMapper).insert(entityCaptor.capture());
    assertThat(entityCaptor.getValue().getRule())
        .isEqualTo(GuardViolationType.TASK_PAUSED_OR_CANCELLED.dbRuleCode());
    assertThat(entityCaptor.getValue().getAction()).isEqualTo("BLOCK");
    verify(approvalFacade, never()).createTodo(any());
    verify(eventPublisher).publishEvent(any(GuardViolatedEvent.class));
  }

  @Test
  void checkWakeupAdmissionCreatesGuardContinueTodoWhenChainDepthExceeded() {
    when(approvalFacade.createTodo(any(CreateHumanTodoCommand.class)))
        .thenReturn(sampleTodo("todo-depth-1"));

    GuardCheckCommand cmd =
        new GuardCheckCommand(
            "team-1",
            "sess-1",
            "conv-1",
            "task-1",
            "msg-3",
            "m-agent-1",
            List.of("m-agent-2"),
            7,
            1);

    GuardCheckResultDto result = service.checkWakeupAdmission(cmd);

    assertThat(result.allowed()).isFalse();
    assertThat(result.violationType()).isEqualTo(GuardViolationType.CHAIN_DEPTH_EXCEEDED.name());
    assertThat(result.todoId()).isEqualTo("todo-depth-1");

    ArgumentCaptor<CreateHumanTodoCommand> todoCaptor =
        ArgumentCaptor.forClass(CreateHumanTodoCommand.class);
    verify(approvalFacade).createTodo(todoCaptor.capture());
    assertThat(todoCaptor.getValue().kind()).isEqualTo("GUARD_CONTINUE");
    assertThat(todoCaptor.getValue().assigneeUserId()).isEqualTo("owner-1");
    assertThat(todoCaptor.getValue().targetType()).isEqualTo("GUARD_EVENT");

    ArgumentCaptor<GuardEventEntity> entityCaptor = ArgumentCaptor.forClass(GuardEventEntity.class);
    verify(guardEventMapper).insert(entityCaptor.capture());
    assertThat(entityCaptor.getValue().getTodoId()).isEqualTo("todo-depth-1");
    assertThat(entityCaptor.getValue().getRule()).isEqualTo("CHAIN_DEPTH");
    verify(eventPublisher).publishEvent(any(GuardViolatedEvent.class));
  }

  @Test
  void checkWakeupAdmissionCreatesGuardContinueTodoWhenPingPongExceeded() {
    when(pingPongCounterStore.incrementAndGet("sess-1", "m-agent-1:m-agent-2", 600)).thenReturn(5L);
    when(approvalFacade.createTodo(any(CreateHumanTodoCommand.class)))
        .thenReturn(sampleTodo("todo-pp-1"));

    GuardCheckCommand cmd =
        new GuardCheckCommand(
            "team-1",
            "sess-1",
            "conv-1",
            "task-1",
            "msg-4",
            "m-agent-2",
            List.of("m-agent-1"),
            2,
            1);

    GuardCheckResultDto result = service.checkWakeupAdmission(cmd);

    assertThat(result.allowed()).isFalse();
    assertThat(result.violationType()).isEqualTo(GuardViolationType.PING_PONG_EXCEEDED.name());
    assertThat(result.todoId()).isEqualTo("todo-pp-1");

    verify(approvalFacade).createTodo(any(CreateHumanTodoCommand.class));
    verify(guardEventMapper).insert(any(GuardEventEntity.class));
    verify(eventPublisher).publishEvent(any(GuardViolatedEvent.class));
  }

  @Test
  void checkWakeupAdmissionRejectsWhenConcurrencyLimitReached() {
    GuardCheckCommand cmd =
        new GuardCheckCommand(
            "team-1", "sess-1", "conv-1", null, "msg-5", "m-human", List.of("m-agent-1"), 0, 4);

    GuardCheckResultDto result = service.checkWakeupAdmission(cmd);

    assertThat(result.allowed()).isFalse();
    assertThat(result.violationType())
        .isEqualTo(GuardViolationType.CONCURRENCY_LIMIT_EXCEEDED.name());
    assertThat(result.todoId()).isNull();

    verify(guardEventMapper).insert(any(GuardEventEntity.class));
    verify(approvalFacade, never()).createTodo(any());
  }

  @Test
  void listGuardEventsReturnsMappedDtos() {
    GuardEventEntity entity = new GuardEventEntity();
    entity.setId("ge-1");
    entity.setTeamId("team-1");
    entity.setTeamSessionId("sess-1");
    entity.setRule("CHAIN_DEPTH");
    entity.setAction("BLOCK");
    entity.setSubject("{\"chainDepth\":7}");
    entity.setTodoId("todo-1");
    entity.setResolved(false);
    entity.setCreateTime(LocalDateTime.now());
    when(guardEventMapper.selectList(any())).thenReturn(List.of(entity));

    List<GuardEventDto> events = service.listGuardEvents("team-1", 20);

    assertThat(events).hasSize(1);
    assertThat(events.get(0).id()).isEqualTo("ge-1");
    assertThat(events.get(0).rule()).isEqualTo("CHAIN_DEPTH");
    assertThat(events.get(0).todoId()).isEqualTo("todo-1");
  }

  private static TeamSummaryDto sampleTeam(String teamId, String ownerUserId) {
    return new TeamSummaryDto(
        teamId,
        "prj-1",
        "研发团队",
        "desc",
        null,
        "ACTIVE",
        ownerUserId,
        "ver-1",
        "def-1",
        "conv-default",
        false,
        null,
        1,
        3,
        LocalDateTime.now(),
        LocalDateTime.now());
  }

  private static HumanTodoDto sampleTodo(String todoId) {
    return new HumanTodoDto(
        todoId,
        "GUARD_CONTINUE",
        "循环防护拦截确认",
        "{}",
        "team-1",
        "sess-1",
        "task-1",
        "GUARD_EVENT",
        "ge-1",
        null,
        null,
        null,
        "owner-1",
        "owner-1",
        LocalDateTime.now().plusHours(24),
        false,
        null,
        "OPEN",
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        1,
        LocalDateTime.now());
  }
}
