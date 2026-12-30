package com.cimi.teams.mailbox.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.agent.api.PermissionDecisionDto;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.RecordUsageCommand;
import com.cimi.teams.context.api.ContextFacade;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessageRecalledEvent;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.im.api.StreamFrameCommand;
import com.cimi.teams.im.api.StreamSnapshotDto;
import com.cimi.teams.mailbox.api.AckBatchResultDto;
import com.cimi.teams.mailbox.api.ClaimBatchResultDto;
import com.cimi.teams.mailbox.api.CompleteTurnCommand;
import com.cimi.teams.mailbox.api.CompleteTurnResultDto;
import com.cimi.teams.mailbox.api.ControlCommandDto;
import com.cimi.teams.mailbox.api.EnqueueMailboxItemCommand;
import com.cimi.teams.mailbox.api.ItemAckCommand;
import com.cimi.teams.mailbox.api.PermissionRequestCommand;
import com.cimi.teams.mailbox.api.PermissionRequestResultDto;
import com.cimi.teams.mailbox.api.ReportAliveResultDto;
import com.cimi.teams.mailbox.domain.MailboxItemStatus;
import com.cimi.teams.mailbox.infrastructure.ActivationEntity;
import com.cimi.teams.mailbox.infrastructure.ActivationItemMapper;
import com.cimi.teams.mailbox.infrastructure.ActivationMapper;
import com.cimi.teams.mailbox.infrastructure.MailboxItemEntity;
import com.cimi.teams.mailbox.infrastructure.MailboxItemMapper;
import com.cimi.teams.mailbox.infrastructure.MailboxLeaseEntity;
import com.cimi.teams.mailbox.infrastructure.MailboxLeaseMapper;
import com.cimi.teams.mailbox.infrastructure.WorkerControlBus;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberPausedEvent;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.messaging.outbox.OutboxService;
import com.cimi.teams.session.api.McpCredentialPrincipalDto;
import com.cimi.teams.session.api.MemberSessionDto;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskPausedEvent;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link MailboxApplicationService} 核心业务编排单元测试（覆盖 R6/R7/R16/R18/R19/R20/R21/R22/R24/R25/R27）。 */
class MailboxApplicationServiceTest {

  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-12T04:00:00Z");
  private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.ofHours(8));
  private static final LocalDateTime NOW = LocalDateTime.now(FIXED_CLOCK);

  private MailboxItemMapper mailboxItemMapper;
  private MailboxLeaseMapper mailboxLeaseMapper;
  private ActivationMapper activationMapper;
  private ActivationItemMapper activationItemMapper;
  private WorkerControlBus workerControlBus;
  private OutboxService outboxService;
  private SessionFacade sessionFacade;
  private ImFacade imFacade;
  private ApprovalFacade approvalFacade;
  private AgentFacade agentFacade;
  private BudgetFacade budgetFacade;
  private OrgFacade orgFacade;
  private DefinitionFacade definitionFacade;
  private TaskFacade taskFacade;
  private ContextFacade contextFacade;
  private WorkspaceFacade workspaceFacade;
  private WorkspaceDispatch dispatch;
  private MailboxApplicationService service;

  @BeforeEach
  void setUp() {
    mailboxItemMapper = mock(MailboxItemMapper.class);
    mailboxLeaseMapper = mock(MailboxLeaseMapper.class);
    activationMapper = mock(ActivationMapper.class);
    activationItemMapper = mock(ActivationItemMapper.class);
    workerControlBus = mock(WorkerControlBus.class);
    outboxService = mock(OutboxService.class);
    sessionFacade = mock(SessionFacade.class);
    imFacade = mock(ImFacade.class);
    approvalFacade = mock(ApprovalFacade.class);
    agentFacade = mock(AgentFacade.class);
    budgetFacade = mock(BudgetFacade.class);
    orgFacade = mock(OrgFacade.class);
    definitionFacade = mock(DefinitionFacade.class);
    taskFacade = mock(TaskFacade.class);
    contextFacade = mock(ContextFacade.class);
    workspaceFacade = mock(WorkspaceFacade.class);

    dispatch = mock(WorkspaceDispatch.class);
    service =
        new MailboxApplicationService(
            dispatch,
            mock(VerificationDispatch.class),
            mailboxItemMapper,
            mailboxLeaseMapper,
            activationMapper,
            activationItemMapper,
            workerControlBus,
            outboxService,
            sessionFacade,
            imFacade,
            approvalFacade,
            agentFacade,
            budgetFacade,
            orgFacade,
            definitionFacade,
            taskFacade,
            contextFacade,
            workspaceFacade,
            FIXED_CLOCK,
            800L,
            Duration.ofSeconds(60),
            2,
            "http://localhost:8080/mcp");
  }

  @Test
  void claimBatchShouldReturnEmptyWithoutAcquiringLeaseOrCreatingActivationR16() {
    when(sessionFacade.findMemberSessionById("ms-1"))
        .thenReturn(Optional.of(activeMemberSession("ms-1")));
    when(mailboxItemMapper.selectReadyBatch(eq("ms-1"), any(), eq(20), isNull()))
        .thenReturn(List.of());

    ClaimBatchResultDto result = service.claimBatch("ms-1", "worker-1", 20);

    assertThat(result.isEmpty()).isTrue();
    assertThat(result.fencingToken()).isZero();
    assertThat(result.activationId()).isNull();
    verify(mailboxLeaseMapper, never()).acquireLeaseAtomic(any(), any(), any(), any(), any());
    verify(activationMapper, never()).insert(any(ActivationEntity.class));
  }

  @Test
  void claimBatchShouldThrowMb4291WhenTeamConcurrencyReachedAndExemptApprovalWaitingR16R22() {
    when(sessionFacade.findMemberSessionById("ms-1"))
        .thenReturn(Optional.of(activeMemberSession("ms-1")));
    MailboxItemEntity item = readyItem("item-1", "ms-1", "task-1", 2);
    when(mailboxItemMapper.selectReadyBatch(eq("ms-1"), any(), eq(20), isNull()))
        .thenReturn(List.of(item));
    when(taskFacade.findTaskById("task-1")).thenReturn(Optional.of(taskDto("task-1", "team-1")));
    when(definitionFacade.getEffectiveGuardPolicy("team-1"))
        .thenReturn(new GuardPolicyDto(5, 3, 60, 1, 800L));

    when(dispatch.admit(eq("team-1"), any(), any(), any(), any()))
        .thenReturn(new WorkspaceDispatch.Admission(List.of(item), false));
    var team = mock(com.cimi.teams.org.api.TeamSummaryDto.class);
    when(team.projectId()).thenReturn("project-1");
    when(orgFacade.requireActiveTeam("team-1")).thenReturn(team);
    when(mailboxItemMapper.updateById(any(MailboxItemEntity.class))).thenReturn(1);
    when(activationMapper.countExecuting("team-1")).thenReturn(1L, 0L);
    // 1. 满载时抛出 MB_4291
    assertThatThrownBy(() -> service.claimBatch("ms-1", "worker-1", 20))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getCode())
        .isEqualTo(TeamsErrorCode.MB_4291.code());
    verify(dispatch).deferTeamConcurrency(List.of(item), "project-1", "team-1", 1L, 1, NOW);
    verify(mailboxLeaseMapper, never()).acquireLeaseAtomic(any(), any(), any(), any(), any());

    // 2. 将在途 Activation 标记为处于审批等待中（R22），豁免并发计数后允许领取

    MailboxLeaseEntity lease = leaseEntity("ms-1", 3L, null, null, null);
    MailboxLeaseEntity acquiredLease =
        leaseEntity("ms-1", 4L, "worker-1", "act-new", NOW.plusSeconds(60));
    when(mailboxLeaseMapper.selectByMemberSessionId("ms-1")).thenReturn(lease, acquiredLease);
    when(mailboxLeaseMapper.acquireLeaseAtomic(
            eq("ms-1"), eq("worker-1"), anyString(), any(), any()))
        .thenReturn(1);

    ClaimBatchResultDto result = service.claimBatch("ms-1", "worker-1", 20);
    assertThat(result.isEmpty()).isFalse();
    assertThat(result.fencingToken()).isEqualTo(4L);
    // R24: 换主调用 revokeCredentialIfHolderChanged
    verify(sessionFacade).revokeCredentialIfHolderChanged("ms-1", "worker-1");
    // R25: Activation 聚合本批待办最大 chain_depth=2
    ArgumentCaptor<ActivationEntity> actCaptor = ArgumentCaptor.forClass(ActivationEntity.class);
    verify(activationMapper).insert(actCaptor.capture());
    assertThat(actCaptor.getValue().getChainDepth()).isEqualTo(2);
  }

  @Test
  void lookPastABlockedPageAndBindOnlyTheAdmittedTask() {
    when(sessionFacade.findMemberSessionById("ms-1"))
        .thenReturn(Optional.of(activeMemberSession("ms-1")));
    var blocked = readyItem("first", "ms-1", "blocked", 4);
    var ready = readyItem("next", "ms-1", "eligible", 1);
    when(mailboxItemMapper.selectReadyBatch("ms-1", NOW, 1, null)).thenReturn(List.of(blocked));
    when(mailboxItemMapper.selectReadyBatch("ms-1", NOW, 1, blocked)).thenReturn(List.of(ready));
    when(taskFacade.findTaskById("blocked")).thenReturn(Optional.of(taskDto("blocked", "team-1")));
    when(dispatch.admit("team-1", null, "blocked", List.of(blocked), NOW))
        .thenReturn(WorkspaceDispatch.Admission.SKIP_PAGE);
    when(dispatch.admit("team-1", null, "blocked", List.of(ready), NOW))
        .thenReturn(new WorkspaceDispatch.Admission(List.of(ready), false));
    when(mailboxLeaseMapper.selectByMemberSessionId("ms-1"))
        .thenReturn(leaseEntity("ms-1", 3L, null, null, null));
    when(mailboxLeaseMapper.acquireLeaseAtomic(
            eq("ms-1"), eq("worker-1"), anyString(), any(), any()))
        .thenReturn(1);
    when(mailboxItemMapper.updateById(ready)).thenReturn(1);
    var claim = service.claimBatch("ms-1", "worker-1", 1);
    assertThat(claim.items()).hasSize(1);
    var activation = ArgumentCaptor.forClass(ActivationEntity.class);
    verify(activationMapper).insert(activation.capture());
    assertThat(activation.getValue().getTaskId()).isEqualTo("eligible");
    assertThat(activation.getValue().getChainDepth()).isEqualTo(1);
    verify(mailboxItemMapper, never()).updateById(blocked);
  }

  @Test
  void renewLeaseShouldFailWithMb4091WhenFencingInvalidOrExpiredR18() {
    when(mailboxLeaseMapper.renewLeaseAtomic(eq("ms-1"), eq("act-1"), eq(3L), any(), any()))
        .thenReturn(0);

    assertThatThrownBy(() -> service.renewLease("ms-1", "act-1", 3L))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getCode())
        .isEqualTo(TeamsErrorCode.MB_4091.code());
  }

  @Test
  void ackBatchShouldRetryWithExponentialBackoffAndReleaseLeaseR18() {
    ActivationEntity act = activationEntity("act-1", "ms-1", "team-1", "worker-1", "RUNNING");
    when(activationMapper.selectById("act-1")).thenReturn(act);
    when(mailboxLeaseMapper.releaseLeaseByActivationAtomic(eq("act-1"), eq(5L), any()))
        .thenReturn(1);

    MailboxItemEntity retryItem = readyItem("item-1", "ms-1", "task-1", 0);
    retryItem.setStatus(MailboxItemStatus.CLAIMED.name());
    retryItem.setAttempt(2);
    when(mailboxItemMapper.selectById("item-1")).thenReturn(retryItem);
    when(mailboxItemMapper.countReadyByMemberSession("ms-1")).thenReturn(1L);

    AckBatchResultDto result =
        service.ackBatch(
            "act-1", 5L, List.of(new ItemAckCommand("item-1", "FAILED_RETRYABLE", "timeout")));

    assertThat(result.hasMoreReady()).isTrue();
    assertThat(retryItem.getStatus()).isEqualTo(MailboxItemStatus.READY.name());
    assertThat(retryItem.getAvailableAt()).isEqualTo(NOW.plusSeconds(10));
    verify(mailboxItemMapper).updateById(retryItem);
  }

  @Test
  void
      completeTurnShouldExecuteCasIdempotentlyAdvanceConsumedSeqRecordUsageAndVoidTodosR6R7R19R21() {
    ActivationEntity act = activationEntity("act-1", "ms-1", "team-1", "worker-1", "RUNNING");
    act.setDraftId("draft-1");
    act.setChainDepth(1);
    when(mailboxLeaseMapper.countValidFencing("act-1", 7L)).thenReturn(1);
    when(activationMapper.selectById("act-1")).thenReturn(act);
    when(activationMapper.completeTurnCas(
            eq("act-1"),
            eq("SUCCEEDED"),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            anyLong(),
            any(),
            any()))
        .thenReturn(1);
    when(sessionFacade.listTeamSessions("team-1"))
        .thenReturn(List.of(teamSession("ts-1", "team-1", "conv-1")));
    when(sessionFacade.findMemberSessionById("ms-1"))
        .thenReturn(Optional.of(activeMemberSession("ms-1")));
    when(imFacade.sendMessage(any(SendMessageCommand.class)))
        .thenReturn(messageDto("msg-final", "conv-1", 42L));

    CompleteTurnCommand cmd =
        new CompleteTurnCommand(
            "act-1",
            7L,
            "SUCCEEDED",
            "end_turn",
            "最终回复内容",
            false,
            null,
            null,
            100L,
            50L,
            0L,
            1500L,
            1200L,
            300L,
            "gpt-5",
            40L,
            NOW,
            "draft-1",
            1,
            "NONE");

    CompleteTurnResultDto result = service.completeTurn(cmd);

    assertThat(result.deduplicated()).isFalse();
    assertThat(result.finalMessageId()).isEqualTo("msg-final");
    assertThat(result.finalMessageSeq()).isEqualTo(42L);

    // R21: 作废未决待办与权限决策
    verify(approvalFacade).voidOpenTodosByActivation("act-1", "ACTIVATION_ENDED");
    verify(agentFacade).voidOpenDecisionsByActivation("act-1");
    // R19: SUCCEEDED 推进 consumed_seq
    verify(sessionFacade).advanceConsumedSeq("ms-1", 40L);
    // R7: 记账含 active_exec_ms
    ArgumentCaptor<RecordUsageCommand> usageCaptor =
        ArgumentCaptor.forClass(RecordUsageCommand.class);
    verify(budgetFacade).recordUsage(usageCaptor.capture());
    assertThat(usageCaptor.getValue().activeExecMs()).isEqualTo(1200L);
    // R6: 发送 STREAM_END
    ArgumentCaptor<StreamFrameCommand> frameCaptor =
        ArgumentCaptor.forClass(StreamFrameCommand.class);
    verify(imFacade).publishStreamFrame(frameCaptor.capture());
    assertThat(frameCaptor.getValue().frameType()).isEqualTo("STREAM_END");
  }

  @Test
  void completeTurnShouldBeIdempotentWhenCasUpdatesZeroRowsR7() {
    ActivationEntity act = activationEntity("act-1", "ms-1", "team-1", "worker-1", "SUCCEEDED");
    act.setFinalMessageId("msg-existing");
    when(mailboxLeaseMapper.countValidFencing("act-1", 7L)).thenReturn(1);
    when(activationMapper.selectById("act-1")).thenReturn(act);
    when(activationMapper.completeTurnCas(
            eq("act-1"),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            anyLong(),
            any(),
            any()))
        .thenReturn(0);

    CompleteTurnCommand cmd =
        new CompleteTurnCommand(
            "act-1",
            7L,
            "SUCCEEDED",
            "end_turn",
            "duplicate",
            false,
            null,
            null,
            10L,
            10L,
            0L,
            100L,
            100L,
            0L,
            "m",
            40L,
            NOW,
            "draft-1",
            1,
            "NONE");

    CompleteTurnResultDto result = service.completeTurn(cmd);

    assertThat(result.deduplicated()).isTrue();
    assertThat(result.finalMessageId()).isEqualTo("msg-existing");
    verify(imFacade, never()).sendMessage(any());
    verify(budgetFacade, never()).recordUsage(any());
  }

  @Test
  void completeTurnShouldNotAdvanceConsumedSeqOnFailedR19AndShouldSendAbortOnEmptyYieldR6() {
    ActivationEntity act = activationEntity("act-2", "ms-1", "team-1", "worker-1", "RUNNING");
    act.setDraftId("draft-2");
    when(mailboxLeaseMapper.countValidFencing("act-2", 9L)).thenReturn(1);
    when(activationMapper.selectById("act-2")).thenReturn(act);
    when(activationMapper.completeTurnCas(
            eq("act-2"),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            anyLong(),
            any(),
            any()))
        .thenReturn(1);
    when(sessionFacade.listTeamSessions("team-1"))
        .thenReturn(List.of(teamSession("ts-1", "team-1", "conv-1")));
    when(sessionFacade.findMemberSessionById("ms-1"))
        .thenReturn(Optional.of(activeMemberSession("ms-1")));

    CompleteTurnCommand cmd =
        new CompleteTurnCommand(
            "act-2",
            9L,
            "YIELDED",
            "end_turn",
            "",
            false,
            null,
            null,
            10L,
            5L,
            0L,
            200L,
            200L,
            0L,
            "m",
            55L,
            NOW,
            "draft-2",
            1,
            "YIELD_WAIT_EVENT");

    service.completeTurn(cmd);

    // R19: YIELDED 推进 consumed_seq
    verify(sessionFacade).advanceConsumedSeq("ms-1", 55L);
    // R6: YIELDED 无文本发 STREAM_ABORT(reason=YIELDED)
    ArgumentCaptor<StreamFrameCommand> frameCaptor =
        ArgumentCaptor.forClass(StreamFrameCommand.class);
    verify(imFacade).publishStreamFrame(frameCaptor.capture());
    assertThat(frameCaptor.getValue().frameType()).isEqualTo("STREAM_ABORT");
    assertThat(frameCaptor.getValue().abortReason()).isEqualTo("YIELDED");
  }

  @Test
  void reconcileByReportAliveShouldReclaimLostActivationAndAbortExpiredRunningR20R6() {
    // 1. Worker 上报 act-expired 仍在运行，但租约已过期 -> 加入 activation_ids_to_abort
    ActivationEntity expiredRunning =
        activationEntity("act-expired", "ms-exp", "team-1", "worker-1", "RUNNING");
    when(activationMapper.selectById("act-expired")).thenReturn(expiredRunning);
    when(mailboxLeaseMapper.selectByMemberSessionId("ms-exp"))
        .thenReturn(leaseEntity("ms-exp", 3L, "worker-1", "act-expired", NOW.minusSeconds(10)));

    // 2. Worker 账面在途 act-lost 未出现在上报列表中 -> 故障回收 + 读快照落 interrupted=true + 发 STREAM_ABORT
    ActivationEntity lostAct =
        activationEntity("act-lost", "ms-lost", "team-1", "worker-1", "RUNNING");
    lostAct.setDraftId("draft-lost");
    lostAct.setParticipationMode("REVIEW");
    when(activationMapper.selectInFlightByWorkerId("worker-1"))
        .thenReturn(List.of(expiredRunning, lostAct));
    when(activationMapper.completeTurnCas(
            eq("act-lost"),
            eq("FAILED"),
            any(),
            any(),
            eq(true),
            eq("WORKER_LOST"),
            any(),
            any(),
            any(),
            any(),
            any(),
            anyLong(),
            any(),
            any()))
        .thenReturn(1);
    MailboxItemEntity claimedItem = readyItem("item-lost", "ms-lost", "task-1", 0);
    claimedItem.setStatus(MailboxItemStatus.CLAIMED.name());
    claimedItem.setAttempt(1);
    when(mailboxItemMapper.selectByActivationId("act-lost")).thenReturn(List.of(claimedItem));
    when(sessionFacade.listTeamSessions("team-1"))
        .thenReturn(List.of(teamSession("ts-1", "team-1", "conv-1")));
    when(imFacade.getStreamSnapshot("act-lost"))
        .thenReturn(
            Optional.of(
                new StreamSnapshotDto(
                    "draft-lost",
                    "act-lost",
                    "conv-1",
                    "member-1",
                    null,
                    1,
                    3L,
                    "中断前的半截内容",
                    List.of(),
                    List.of(),
                    true,
                    FIXED_INSTANT)));
    when(imFacade.sendMessage(any(SendMessageCommand.class)))
        .thenReturn(messageDto("msg-int", "conv-1", 99L));

    ReportAliveResultDto result =
        service.reconcileByReportAlive("worker-1", List.of("act-expired"));

    assertThat(result.activationIdsToAbort()).containsExactly("act-expired");
    assertThat(result.reconciledFailedCount()).isEqualTo(1);
    verify(mailboxLeaseMapper).forceTakeoverLeaseAtomic(eq("ms-lost"), eq("act-lost"), any());
    assertThat(claimedItem.getStatus()).isEqualTo(MailboxItemStatus.READY.name());

    ArgumentCaptor<SendMessageCommand> msgCaptor =
        ArgumentCaptor.forClass(SendMessageCommand.class);
    verify(imFacade).sendMessage(msgCaptor.capture());
    assertThat(msgCaptor.getValue().interrupted()).isTrue();
    assertThat(msgCaptor.getValue().causationType()).isEqualTo("ACTIVATION");
    assertThat(msgCaptor.getValue().content()).containsEntry("participationMode", "REVIEW");
    verify(imFacade).publishStreamFrame(any(StreamFrameCommand.class));
  }

  @Test
  void cancelAndPauseEventsShouldCascadeCancelChainReadyItemsAndPublishControlR27() {
    ActivationEntity act = activationEntity("act-1", "ms-1", "team-1", "worker-1", "RUNNING");
    when(activationMapper.selectById("act-1")).thenReturn(act);
    when(activationMapper.completeTurnCas(
            eq("act-1"),
            eq("CANCELLED"),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            anyLong(),
            any(),
            any()))
        .thenReturn(1);

    service.cancelActivation("act-1", "stop now", "user-1");

    verify(mailboxItemMapper).cancelChainReadyByTeamSession(eq("ts-1"), eq("stop now"), any());
    ArgumentCaptor<ControlCommandDto> cmdCaptor = ArgumentCaptor.forClass(ControlCommandDto.class);
    verify(workerControlBus).publish(cmdCaptor.capture());
    assertThat(cmdCaptor.getValue().type())
        .isEqualTo(MailboxApplicationService.CMD_CANCEL_ACTIVATION);
    assertThat(cmdCaptor.getValue().workerId()).isEqualTo("worker-1");

    // 成员暂停事件
    when(activationMapper.selectInFlightByTeamMemberId("member-1")).thenReturn(List.of(act));
    service.onTeamMemberPaused(
        TeamMemberPausedEvent.of("team-1", "prj-1", "member-1", "agt-1", true, "admin", "pause"));
    verify(mailboxItemMapper).cancelChainReadyByTeamMember(eq("member-1"), eq("pause"), any());

    // 任务暂停事件
    when(sessionFacade.listTeamSessions("team-1"))
        .thenReturn(List.of(teamSession("ts-1", "team-1", "conv-1")));
    when(activationMapper.selectInFlightByTeamSessionId("ts-1")).thenReturn(List.of(act));
    service.onTaskPaused(
        TaskPausedEvent.of("task-1", "root-1", "team-1", "conv-1", "pause task", "u1"));
    verify(mailboxItemMapper).cancelChainReadyByTeamSession(eq("ts-1"), eq("pause task"), any());

    // 消息撤回事件
    service.onMessageRecalled(MessageRecalledEvent.of("conv-1", "msg-1", 10L, "tomb-1", 11L, "u1"));
    verify(mailboxItemMapper)
        .cancelReadyByTriggerRef(eq("MESSAGE"), eq("msg-1"), anyString(), any());
  }

  @Test
  void scanWakeableSessionsShouldAppendMailboxReadyOutboxR16() {
    when(mailboxItemMapper.selectWakeableMemberSessionIds(any(), eq(50)))
        .thenReturn(List.of("ms-1", "ms-2"));
    when(mailboxItemMapper.countReadyByMemberSession("ms-1")).thenReturn(2L);
    when(mailboxItemMapper.countReadyByMemberSession("ms-2")).thenReturn(0L);
    when(sessionFacade.findMemberSessionById("ms-1"))
        .thenReturn(Optional.of(activeMemberSession("ms-1")));

    when(sessionFacade.findTeamSessionById("ts-1"))
        .thenReturn(Optional.of(teamSession("ts-1", "team-1", "conv-1")));
    int woken = service.scanWakeableSessions(50);

    assertThat(woken).isEqualTo(1);
    verify(outboxService).append(eq(MailboxApplicationService.TOPIC_MAILBOX), eq("ms-1"), any());
  }

  @Test
  void reviewDeniesToolWritesBeforeAgentAllowsOrAnyApprovalRequest() {
    var act = activationEntity("act-1", "ms-1", "team-1", "worker-1", "RUNNING");
    act.setParticipationMode("REVIEW");
    when(mailboxLeaseMapper.countValidFencing("act-1", 5L)).thenReturn(1);
    when(activationMapper.lockForReport(eq("act-1"), eq(5L), any())).thenReturn(act);
    var result =
        service.requestPermission(
            new PermissionRequestCommand(
                "act-1", 5L, "update", "edit", "修改文档", "", List.of("ALLOW_ONCE"), null));
    assertThat(result.decision()).isEqualTo("REJECT_ONCE");
    assertThat(result.source()).isEqualTo("PLATFORM_DENY");
    assertThat(result.todoId()).isNull();
    verify(agentFacade, never()).evaluateToolPermission(any());
    verify(approvalFacade, never()).createPermissionTodo(any(), any());
  }

  @Test
  void requestPermissionShouldCreateTodoWhenPendingAndValidateMcpHolderR21R24() {
    ActivationEntity act = activationEntity("act-1", "ms-1", "team-1", "worker-1", "RUNNING");
    when(mailboxLeaseMapper.countValidFencing("act-1", 5L)).thenReturn(1);
    when(activationMapper.lockForReport(eq("act-1"), eq(5L), any())).thenReturn(act);
    when(agentFacade.evaluateToolPermission(any()))
        .thenReturn(
            new PermissionDecisionDto(
                "dec-1",
                "act-1",
                "ms-1",
                "tc-1",
                "bash",
                "Run rm",
                "rm -rf /tmp/x",
                "rm *",
                "PENDING",
                null,
                null,
                "todo-1",
                null,
                NOW,
                null));
    when(approvalFacade.createPermissionTodo(eq("todo-1"), any()))
        .thenReturn(
            new HumanTodoDto(
                "todo-1",
                "PERMISSION_APPROVAL",
                "Run rm",
                "{}",
                "team-1",
                "ts-1",
                "task-1",
                "PERMISSION_DECISION",
                "dec-1",
                null,
                "member-1",
                "act-1",
                "u1",
                "u1",
                NOW.plusMinutes(30),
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
                0,
                NOW));

    PermissionRequestResultDto res =
        service.requestPermission(
            new PermissionRequestCommand(
                "act-1",
                5L,
                "tc-1",
                "bash",
                "Run rm",
                "rm -rf /tmp/x",
                List.of("ALLOW_ONCE"),
                "rm *"));

    assertThat(res.status()).isEqualTo("PENDING");
    assertThat(res.todoId()).isEqualTo("todo-1");
    verify(approvalFacade).createPermissionTodo(eq("todo-1"), any());

    // R24: MCP 凭证持有者与租约持有者不一致时抛 MCP_4031
    when(sessionFacade.validateMcpCredential("raw-tok", null))
        .thenReturn(
            new McpCredentialPrincipalDto(
                "ms-1",
                "ts-1",
                "team-1",
                "member-1",
                "worker-old",
                "OPENCODE_ACP",
                NOW.plusHours(1)));
    when(mailboxLeaseMapper.selectByMemberSessionId("ms-1"))
        .thenReturn(leaseEntity("ms-1", 6L, "worker-new", "act-1", NOW.plusSeconds(60)));

    assertThatThrownBy(() -> service.validateMcpSessionAndGetActiveActivation("Bearer raw-tok"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getCode())
        .isEqualTo(TeamsErrorCode.MCP_4031.code());
  }

  @Test
  void enqueueItemsShouldDeduplicateAndPublishOutbox() {
    when(sessionFacade.findMemberSessionById("ms-1"))
        .thenReturn(Optional.of(activeMemberSession("ms-1")));
    when(mailboxItemMapper.selectOne(any())).thenReturn(null);
    EnqueueMailboxItemCommand cmd =
        new EnqueueMailboxItemCommand(
            "ms-1",
            "member-1",
            "ts-1",
            "team-1",
            "MESSAGE_MENTION",
            "MESSAGE",
            "msg-1",
            "task-1",
            5,
            "MSG:msg-1:member-1",
            true,
            "dec-1",
            0,
            NOW);

    var inserted = service.enqueueItems(List.of(cmd));

    assertThat(inserted).hasSize(1);
    verify(mailboxItemMapper).insert(any(MailboxItemEntity.class));
    verify(outboxService).append(eq(MailboxApplicationService.TOPIC_MAILBOX), eq("ms-1"), any());
  }

  // ---- 测试辅助构造 ----

  private static MemberSessionDto activeMemberSession(String id) {
    return new MemberSessionDto(
        id,
        "ts-1",
        "member-1",
        "ver-1",
        "OPENCODE_ACP",
        "ps-1",
        "ACTIVE",
        null,
        "worker-1",
        NOW,
        NOW.plusHours(2),
        null,
        10L,
        NOW,
        null,
        1,
        NOW,
        NOW);
  }

  private static TeamSessionDto teamSession(String id, String teamId, String convId) {
    return new TeamSessionDto(
        id, teamId, "TASK", "tv-1", "cdv-1", "{}", "root-1", convId, "ACTIVE", 0, null, 1, NOW,
        NOW);
  }

  private static TaskDto taskDto(String id, String teamId) {
    return new TaskDto(
        id,
        teamId,
        "ts-1",
        id,
        null,
        0,
        "Task",
        "Desc",
        "Criteria",
        "IN_PROGRESS",
        false,
        null,
        null,
        null,
        null,
        "MEDIUM",
        "u1",
        "u1",
        "member-1",
        "u1",
        "SELF",
        null,
        NOW,
        null,
        1,
        "conv-1",
        "ws-1",
        null,
        List.of(),
        false,
        null,
        1,
        NOW,
        NOW);
  }

  private static MailboxItemEntity readyItem(
      String id, String msId, String taskId, int chainDepth) {
    MailboxItemEntity e = new MailboxItemEntity();
    e.setId(id);
    e.setMemberSessionId(msId);
    e.setTeamMemberId("member-1");
    e.setTeamSessionId("ts-1");
    e.setTriggerType("MESSAGE_MENTION");
    e.setTriggerRefType("MESSAGE");
    e.setTriggerRefId("msg-1");
    e.setTaskId(taskId);
    e.setPriority(5);
    e.setDedupKey("DEDUP:" + id);
    e.setMergeable(true);
    e.setChainDepth(chainDepth);
    e.setStatus(MailboxItemStatus.READY.name());
    e.setAttempt(0);
    e.setAvailableAt(NOW.minusSeconds(1));
    return e;
  }

  private static MailboxLeaseEntity leaseEntity(
      String msId, long token, String holder, String actId, LocalDateTime expiresAt) {
    MailboxLeaseEntity e = new MailboxLeaseEntity();
    e.setId("lease-" + msId);
    e.setMemberSessionId(msId);
    e.setFencingToken(token);
    e.setHolderWorkerId(holder);
    e.setActivationId(actId);
    e.setExpiresAt(expiresAt);
    return e;
  }

  private static ActivationEntity activationEntity(
      String id, String msId, String teamId, String workerId, String status) {
    ActivationEntity e = new ActivationEntity();
    e.setId(id);
    e.setRequestId("req-" + id);
    e.setMemberSessionId(msId);
    e.setTeamMemberId("member-1");
    e.setTeamSessionId("ts-1");
    e.setTeamId(teamId);
    e.setTaskId("task-1");
    e.setProviderCode("OPENCODE_ACP");
    e.setFencingToken(5L);
    e.setWorkerId(workerId);
    e.setStatus(status);
    e.setChainDepth(0);
    e.setAttempt(1);
    e.setClaimedAt(NOW.minusSeconds(30));
    e.setStatusSeq(0);
    return e;
  }

  private static MessageDto messageDto(String id, String convId, long seq) {
    return new MessageDto(
        id,
        convId,
        seq,
        "member-1",
        "AGENT",
        "AGENT_OUTPUT",
        "NORMAL",
        "CONVERSATION",
        true,
        Map.of("markdown", "ok"),
        "ok",
        null,
        null,
        null,
        null,
        0,
        "act-1",
        "draft-1",
        1,
        false,
        "NORMAL",
        null,
        null,
        List.of(),
        NOW);
  }
}
