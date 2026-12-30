package com.cimi.teams.approval.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.approval.api.AcceptanceRecordDto;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.DecideTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.SubmitAcceptanceCommand;
import com.cimi.teams.approval.api.TodoCreatedEvent;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.approval.api.TodoSummaryDto;
import com.cimi.teams.approval.api.TodoVoidedEvent;
import com.cimi.teams.approval.domain.AcceptanceStatus;
import com.cimi.teams.approval.domain.HumanTodoStatus;
import com.cimi.teams.approval.domain.HumanTodoType;
import com.cimi.teams.approval.domain.TodoDomainRules;
import com.cimi.teams.approval.infrastructure.AcceptanceRecordEntity;
import com.cimi.teams.approval.infrastructure.AcceptanceRecordMapper;
import com.cimi.teams.approval.infrastructure.ApprovalDecisionEntity;
import com.cimi.teams.approval.infrastructure.ApprovalDecisionMapper;
import com.cimi.teams.approval.infrastructure.HumanTodoEntity;
import com.cimi.teams.approval.infrastructure.HumanTodoMapper;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.SendNotificationCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.workspace.api.ArtifactVersionDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.ObjectMapper;

/** {@link ApprovalApplicationService} 核心用例单元测试。 */
class ApprovalApplicationServiceTest {

  private HumanTodoMapper humanTodoMapper;
  private ApprovalDecisionMapper approvalDecisionMapper;
  private AcceptanceRecordMapper acceptanceRecordMapper;
  private NotificationFacade notificationFacade;
  private AgentFacade agentFacade;
  private WorkspaceFacade workspaceFacade;
  private OrgFacade orgFacade;
  private ApplicationEventPublisher eventPublisher;
  private ApprovalApplicationService service;

  @BeforeEach
  void setUp() {
    humanTodoMapper = mock(HumanTodoMapper.class);
    approvalDecisionMapper = mock(ApprovalDecisionMapper.class);
    acceptanceRecordMapper = mock(AcceptanceRecordMapper.class);
    notificationFacade = mock(NotificationFacade.class);
    agentFacade = mock(AgentFacade.class);
    workspaceFacade = mock(WorkspaceFacade.class);
    orgFacade = mock(OrgFacade.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    service =
        new ApprovalApplicationService(
            humanTodoMapper,
            approvalDecisionMapper,
            acceptanceRecordMapper,
            notificationFacade,
            agentFacade,
            workspaceFacade,
            orgFacade,
            eventPublisher,
            new ObjectMapper());
  }

  @Test
  void createTodoPersistsNotifiesAndPublishesCreatedEvent() {
    when(orgFacade.findTeamById("team-1"))
        .thenReturn(
            Optional.of(
                new TeamSummaryDto(
                    "team-1",
                    "prj-1",
                    "研发组",
                    null,
                    null,
                    "ACTIVE",
                    "owner-1",
                    null,
                    null,
                    null,
                    false,
                    null,
                    0,
                    2L,
                    LocalDateTime.now(),
                    LocalDateTime.now())));

    HumanTodoDto dto =
        service.createTodo(
            new CreateHumanTodoCommand(
                "GENERAL_APPROVAL",
                "审批上线方案",
                "{\"action\":\"deploy\"}",
                "team-1",
                "sess-1",
                "task-1",
                "TASK",
                "task-1",
                1,
                "mem-agent",
                "act-1",
                "user-1",
                null,
                null,
                null,
                "mem-agent"));

    assertThat(dto.status()).isEqualTo("OPEN");
    assertThat(dto.kind()).isEqualTo("GENERAL_APPROVAL");
    assertThat(dto.escalateToUserId()).isEqualTo("owner-1");
    verify(humanTodoMapper).insert(any(HumanTodoEntity.class));

    ArgumentCaptor<SendNotificationCommand> notifyCaptor =
        ArgumentCaptor.forClass(SendNotificationCommand.class);
    verify(notificationFacade).sendNotification(notifyCaptor.capture());
    assertThat(notifyCaptor.getValue().userId()).isEqualTo("user-1");
    assertThat(notifyCaptor.getValue().category()).isEqualTo("APPROVAL");

    verify(eventPublisher).publishEvent(any(TodoCreatedEvent.class));
  }

  @Test
  void decideTodoCasConflictReturnsTodo4091WithExistingDecision() {
    HumanTodoEntity openEntity =
        buildTodo("todo-1", HumanTodoType.GENERAL_APPROVAL, HumanTodoStatus.OPEN);
    HumanTodoEntity decidedEntity =
        buildTodo("todo-1", HumanTodoType.GENERAL_APPROVAL, HumanTodoStatus.DECIDED);
    decidedEntity.setDecision("APPROVE");
    decidedEntity.setVersion(1);

    when(humanTodoMapper.selectById("todo-1")).thenReturn(openEntity, decidedEntity);
    when(humanTodoMapper.casDecideWithVersion(
            eq("todo-1"), eq("user-1"), any(), eq("REJECT"), eq("不同意"), eq("IM_CARD"), eq(0)))
        .thenReturn(0);

    assertThatThrownBy(
            () ->
                service.decideTodo(
                    new DecideTodoCommand(
                        "todo-1", "user-1", "REJECT", "不同意", null, "IM_CARD", 0, false, null)))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TODO_4091);
              assertThat(biz.getDetails()).containsEntry("decision", "APPROVE");
            });

    verify(approvalDecisionMapper, never()).insert(any(ApprovalDecisionEntity.class));
    verify(eventPublisher, never()).publishEvent(any(TodoDecidedEvent.class));
  }

  @Test
  void decideVoidedTodoThrowsTodo4221() {
    HumanTodoEntity voided =
        buildTodo("todo-void", HumanTodoType.PERMISSION_APPROVAL, HumanTodoStatus.VOIDED);
    voided.setVoidReason(TodoDomainRules.VOID_REASON_ACTIVATION_ENDED);
    when(humanTodoMapper.selectById("todo-void")).thenReturn(voided);

    assertThatThrownBy(
            () ->
                service.decideTodo(
                    new DecideTodoCommand(
                        "todo-void",
                        "user-1",
                        "ALLOW_ONCE",
                        null,
                        null,
                        "WORKBENCH",
                        0,
                        false,
                        null)))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TODO_4221);
              assertThat(biz.getDetails())
                  .containsEntry("voidReason", TodoDomainRules.VOID_REASON_ACTIVATION_ENDED);
            });

    verify(agentFacade, never())
        .recordHumanDecision(anyString(), anyString(), anyBoolean(), any(), anyString());
  }

  @Test
  void decidePermissionTodoCallbacksAgentFacadeAndPublishesDecidedEvent() {
    HumanTodoEntity permTodo =
        buildTodo("todo-perm", HumanTodoType.PERMISSION_APPROVAL, HumanTodoStatus.OPEN);
    permTodo.setTargetType("PERMISSION_DECISION");
    permTodo.setTargetId("perm-dec-1");
    permTodo.setActivationId("act-9");

    HumanTodoEntity afterDecide =
        buildTodo("todo-perm", HumanTodoType.PERMISSION_APPROVAL, HumanTodoStatus.DECIDED);
    afterDecide.setTargetType("PERMISSION_DECISION");
    afterDecide.setTargetId("perm-dec-1");
    afterDecide.setActivationId("act-9");
    afterDecide.setDecision("ALLOW_ALWAYS");
    afterDecide.setDecidedBy("user-1");
    afterDecide.setDecidedVia("IM_CARD");
    afterDecide.setVersion(1);

    when(humanTodoMapper.selectById("todo-perm")).thenReturn(permTodo, afterDecide);
    when(humanTodoMapper.casDecide(
            eq("todo-perm"), eq("user-1"), any(), eq("ALLOW_ALWAYS"), eq(null), eq("IM_CARD")))
        .thenReturn(1);

    HumanTodoDto result =
        service.decideTodo(
            new DecideTodoCommand(
                "todo-perm",
                "user-1",
                "ALLOW_ALWAYS",
                null,
                null,
                "IM_CARD",
                null,
                true,
                "git status*"));

    assertThat(result.status()).isEqualTo("DECIDED");
    assertThat(result.decision()).isEqualTo("ALLOW_ALWAYS");

    verify(approvalDecisionMapper).insert(any(ApprovalDecisionEntity.class));
    verify(agentFacade)
        .recordHumanDecision("perm-dec-1", "ALLOW_ALWAYS", true, "git status*", "user-1");

    ArgumentCaptor<TodoDecidedEvent> eventCaptor = ArgumentCaptor.forClass(TodoDecidedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().todoId()).isEqualTo("todo-perm");
    assertThat(eventCaptor.getValue().activationId()).isEqualTo("act-9");
    assertThat(eventCaptor.getValue().decision()).isEqualTo("ALLOW_ALWAYS");
    assertThat(eventCaptor.getValue().rememberInSession()).isTrue();
  }

  @Test
  void voidOpenTodosByActivationMarksVoidedAndCallbacksAgentFacade() {
    HumanTodoEntity open1 =
        buildTodo("todo-a", HumanTodoType.PERMISSION_APPROVAL, HumanTodoStatus.OPEN);
    open1.setActivationId("act-ended");
    HumanTodoEntity open2 = buildTodo("todo-b", HumanTodoType.CLARIFICATION, HumanTodoStatus.OPEN);
    open2.setActivationId("act-ended");

    when(humanTodoMapper.selectList(any())).thenReturn(List.of(open1, open2));
    when(humanTodoMapper.voidOpenByActivation(
            eq("act-ended"), eq(TodoDomainRules.VOID_REASON_ACTIVATION_ENDED), eq("system"), any()))
        .thenReturn(2);

    int count = service.voidOpenTodosByActivation("act-ended", null);

    assertThat(count).isEqualTo(2);
    verify(agentFacade).voidOpenDecisionsByActivation("act-ended");
    ArgumentCaptor<TodoVoidedEvent> voidCaptor = ArgumentCaptor.forClass(TodoVoidedEvent.class);
    verify(eventPublisher, org.mockito.Mockito.times(2)).publishEvent(voidCaptor.capture());
    assertThat(voidCaptor.getAllValues())
        .extracting(TodoVoidedEvent::voidReason)
        .containsOnly(TodoDomainRules.VOID_REASON_ACTIVATION_ENDED);
  }

  @Test
  void taskDeliveryLocksFreshVersionsAgainstCompetingAcceptance() {
    var version = mock(ArtifactVersionDto.class);
    when(workspaceFacade.getArtifactVersion("ver-1")).thenReturn(Optional.of(version));
    var delivery =
        new SubmitAcceptanceCommand(
            "team-1",
            null,
            "task-1",
            "预案",
            "MANUAL",
            "TASK_DELIVERY",
            2,
            List.of("ver-1"),
            "mem-dev",
            "回滚条件",
            "user-acceptor",
            null,
            null,
            "dev");
    when(version.status()).thenReturn("REJECTED");
    assertThatThrownBy(() -> service.submitAcceptance(delivery))
        .isInstanceOf(BizException.class)
        .hasMessageContaining("新版本");

    when(version.status()).thenReturn("PUBLISHED");
    var record = new AcceptanceRecordEntity();
    record.setPurpose("TASK_DELIVERY");
    record.setArtifactVersionIds("[\"ver-1\"]");
    when(acceptanceRecordMapper.selectList(any())).thenReturn(List.of(record));
    var other =
        new SubmitAcceptanceCommand(
            "team-1",
            null,
            "task-1",
            "预案",
            "SELF",
            "DELIVERY",
            null,
            List.of("ver-1"),
            "mem-dev",
            "回滚条件",
            null,
            null,
            null,
            "dev");
    assertThatThrownBy(() -> service.submitAcceptance(other))
        .isInstanceOf(BizException.class)
        .hasMessageContaining("其他验收清单");
    verify(acceptanceRecordMapper, never()).insert(any(AcceptanceRecordEntity.class));
  }

  @Test
  void submitAcceptanceAndRejectReworkUpdatesWorkspaceArtifactVersion() {
    ArtifactVersionDto v1 =
        new ArtifactVersionDto(
            "ver-1",
            "art-1",
            1,
            "/design.md",
            "fs-1",
            "hash-1",
            1024L,
            "text/markdown",
            "v1",
            "PUBLISHED",
            "mem-dev",
            null,
            LocalDateTime.now());
    when(workspaceFacade.getArtifactVersion("ver-1")).thenReturn(Optional.of(v1));
    when(acceptanceRecordMapper.selectList(any())).thenReturn(List.of());
    when(orgFacade.findTeamById("team-1")).thenReturn(Optional.empty());

    AcceptanceRecordDto submitted =
        service.submitAcceptance(
            new SubmitAcceptanceCommand(
                "team-1",
                "sess-1",
                "task-1",
                "接口改造",
                "MANUAL",
                "DELIVERY",
                null,
                List.of("ver-1"),
                "mem-dev",
                "请验收 v1",
                "user-acceptor",
                null,
                null,
                "mem-dev"));

    assertThat(submitted.artifactVersionId()).isEqualTo("ver-1");
    assertThat(submitted.status()).isEqualTo(AcceptanceStatus.PENDING.name());
    assertThat(submitted.todoId()).isNotBlank();
    verify(acceptanceRecordMapper).insert(any(AcceptanceRecordEntity.class));

    // 模拟验收人驳回返工
    AcceptanceRecordEntity storedRecord = new AcceptanceRecordEntity();
    storedRecord.setId(submitted.id());
    storedRecord.setTeamId("team-1");
    storedRecord.setTaskId("task-1");
    storedRecord.setArtifactVersionId("ver-1");
    storedRecord.setArtifactVersionIds("[\"ver-1\"]");
    storedRecord.setStatus(AcceptanceStatus.PENDING.name());

    HumanTodoEntity acceptTodo =
        buildTodo(submitted.todoId(), HumanTodoType.TASK_ACCEPTANCE, HumanTodoStatus.OPEN);
    acceptTodo.setAssigneeUserId("user-acceptor");
    acceptTodo.setTargetType("ACCEPTANCE_RECORD");
    acceptTodo.setTargetId(submitted.id());

    when(humanTodoMapper.selectById(submitted.todoId())).thenReturn(acceptTodo);
    when(humanTodoMapper.casDecide(
            eq(submitted.todoId()),
            eq("user-acceptor"),
            any(),
            eq("REJECT"),
            eq("分页字段名不符合规范"),
            eq("WORKBENCH")))
        .thenReturn(1);
    when(acceptanceRecordMapper.selectById(submitted.id())).thenReturn(storedRecord);

    service.decideTodo(
        new DecideTodoCommand(
            submitted.todoId(),
            "user-acceptor",
            "REJECT",
            "分页字段名不符合规范",
            "修改为 pageNo/pageSize 后重新发布 v2",
            "WORKBENCH",
            null,
            false,
            null));

    assertThat(storedRecord.getStatus()).isEqualTo(AcceptanceStatus.REJECTED.name());
    assertThat(storedRecord.getReason()).isEqualTo("分页字段名不符合规范");
    assertThat(storedRecord.getReworkTarget()).isEqualTo("修改为 pageNo/pageSize 后重新发布 v2");
    verify(workspaceFacade).markArtifactVersionAcceptance("ver-1", false, "user-acceptor");
  }

  @Test
  void expireOverdueTodosMarksExpiredAndEscalatesToTeamOwner() {
    HumanTodoEntity overdueTodo =
        buildTodo("todo-late", HumanTodoType.GENERAL_APPROVAL, HumanTodoStatus.OPEN);
    overdueTodo.setDueAt(LocalDateTime.now().minusHours(2));
    overdueTodo.setEscalateToUserId(null);

    when(humanTodoMapper.selectList(any())).thenReturn(List.of(overdueTodo));
    when(humanTodoMapper.casExpireAndEscalate(eq("todo-late"), any(), eq("system"))).thenReturn(1);
    when(orgFacade.findTeamById("team-1"))
        .thenReturn(
            Optional.of(
                new TeamSummaryDto(
                    "team-1",
                    "prj-1",
                    "研发组",
                    null,
                    null,
                    "ACTIVE",
                    "team-owner-1",
                    null,
                    null,
                    null,
                    false,
                    null,
                    0,
                    3L,
                    LocalDateTime.now(),
                    LocalDateTime.now())));

    int expired = service.expireOverdueTodos();

    assertThat(expired).isEqualTo(1);
    ArgumentCaptor<SendNotificationCommand> captor =
        ArgumentCaptor.forClass(SendNotificationCommand.class);
    verify(notificationFacade).sendNotification(captor.capture());
    assertThat(captor.getValue().userId()).isEqualTo("team-owner-1");
    assertThat(captor.getValue().type()).isEqualTo("TODO_OVERDUE_ESCALATED");
    assertThat(captor.getValue().priority()).isEqualTo("URGENT");
  }

  @Test
  void getMyTodoSummaryAggregatesOpenAndOverdueCounts() {
    HumanTodoEntity t1 = buildTodo("t1", HumanTodoType.PERMISSION_APPROVAL, HumanTodoStatus.OPEN);
    t1.setDueAt(LocalDateTime.now().minusMinutes(5));
    HumanTodoEntity t2 = buildTodo("t2", HumanTodoType.TASK_ACCEPTANCE, HumanTodoStatus.OPEN);
    t2.setDueAt(LocalDateTime.now().plusHours(5));

    when(humanTodoMapper.selectList(any())).thenReturn(List.of(t1, t2));

    TodoSummaryDto summary = service.getMyTodoSummary("user-1");
    assertThat(summary.open()).isEqualTo(2L);
    assertThat(summary.overdue()).isEqualTo(1L);
    assertThat(summary.byKind())
        .containsEntry("PERMISSION_APPROVAL", 1L)
        .containsEntry("TASK_ACCEPTANCE", 1L);
  }

  private static HumanTodoEntity buildTodo(String id, HumanTodoType type, HumanTodoStatus status) {
    HumanTodoEntity entity = new HumanTodoEntity();
    entity.setId(id);
    entity.setKind(type.name());
    entity.setTitle("测试待办");
    entity.setContent("{}");
    entity.setTeamId("team-1");
    entity.setTaskId("task-1");
    entity.setAssigneeUserId("user-1");
    entity.setStatus(status.name());
    entity.setVersion(0);
    entity.setCreateTime(LocalDateTime.now());
    return entity;
  }
}
