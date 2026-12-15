package com.cimi.teams.mailbox.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.contracts.worker.v1.ActivationContext;
import com.cimi.teams.contracts.worker.v1.ClaimBatchRequest;
import com.cimi.teams.contracts.worker.v1.ClaimBatchResponse;
import com.cimi.teams.contracts.worker.v1.CompleteTurnRequest;
import com.cimi.teams.contracts.worker.v1.CompleteTurnResponse;
import com.cimi.teams.contracts.worker.v1.ControlCommand;
import com.cimi.teams.contracts.worker.v1.GetActivationContextRequest;
import com.cimi.teams.contracts.worker.v1.GetPermissionDecisionRequest;
import com.cimi.teams.contracts.worker.v1.GetPermissionDecisionResponse;
import com.cimi.teams.contracts.worker.v1.IssueMcpCredentialRequest;
import com.cimi.teams.contracts.worker.v1.IssueMcpCredentialResponse;
import com.cimi.teams.contracts.worker.v1.ProgressEvent;
import com.cimi.teams.contracts.worker.v1.ReportAliveRequest;
import com.cimi.teams.contracts.worker.v1.ReportAliveResponse;
import com.cimi.teams.contracts.worker.v1.RequestPermissionRequest;
import com.cimi.teams.contracts.worker.v1.RequestPermissionResponse;
import com.cimi.teams.contracts.worker.v1.StreamProgressResponse;
import com.cimi.teams.contracts.worker.v1.TextDelta;
import com.cimi.teams.contracts.worker.v1.Usage;
import com.cimi.teams.contracts.worker.v1.WatchControlsRequest;
import com.cimi.teams.mailbox.api.ActivationContextDto;
import com.cimi.teams.mailbox.api.ClaimBatchResultDto;
import com.cimi.teams.mailbox.api.CompleteTurnResultDto;
import com.cimi.teams.mailbox.api.ControlCommandDto;
import com.cimi.teams.mailbox.api.IssuedMcpEndpointDto;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.MailboxItemDto;
import com.cimi.teams.mailbox.api.PermissionDecisionQueryResultDto;
import com.cimi.teams.mailbox.api.PermissionRequestResultDto;
import com.cimi.teams.mailbox.api.ReportAliveResultDto;
import com.cimi.teams.mailbox.infrastructure.RedisWorkerControlBus;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** 全部 Worker gRPC 服务端适配器单元测试。 */
class MailboxGrpcServicesTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 12, 0, 0);

  @Test
  void mailboxGrpcServiceShouldMapClaimBatchAndErrors() {
    MailboxFacade facade = mock(MailboxFacade.class);
    MailboxGrpcService grpc = new MailboxGrpcService(facade);

    MailboxItemDto item =
        new MailboxItemDto(
            "item-1",
            "ms-1",
            "m1",
            "ts-1",
            "MESSAGE_MENTION",
            "MESSAGE",
            "msg-1",
            "task-1",
            5,
            "k1",
            true,
            null,
            1,
            "CLAIMED",
            "act-1",
            1,
            NOW,
            null,
            NOW);
    when(facade.claimBatch("ms-1", "w1", 10))
        .thenReturn(
            new ClaimBatchResultDto(
                "act-1",
                "req-1",
                3L,
                NOW.plusSeconds(60),
                List.of(item),
                "ms-1",
                "ts-1",
                "m1",
                "DevAgent",
                "OPENCODE_ACP",
                "ps-1",
                "def-1",
                1,
                "gpt-5",
                "sys",
                "/ws",
                "draft-1",
                1));

    CapturingObserver<ClaimBatchResponse> okObserver = new CapturingObserver<>();
    grpc.claimBatch(
        ClaimBatchRequest.newBuilder()
            .setMemberSessionId("ms-1")
            .setWorkerId("w1")
            .setMaxItems(10)
            .build(),
        okObserver);

    assertThat(okObserver.error).isNull();
    assertThat(okObserver.values).hasSize(1);
    assertThat(okObserver.values.get(0).getActivationId()).isEqualTo("act-1");
    assertThat(okObserver.values.get(0).getFencingToken()).isEqualTo(3L);
    assertThat(okObserver.values.get(0).getItemsCount()).isEqualTo(1);

    // MB_4291 映射为 RESOURCE_EXHAUSTED
    when(facade.claimBatch("ms-2", "w1", 10)).thenThrow(new BizException(TeamsErrorCode.MB_4291));
    CapturingObserver<ClaimBatchResponse> errObserver = new CapturingObserver<>();
    grpc.claimBatch(
        ClaimBatchRequest.newBuilder()
            .setMemberSessionId("ms-2")
            .setWorkerId("w1")
            .setMaxItems(10)
            .build(),
        errObserver);
    assertThat(errObserver.error).isInstanceOf(StatusRuntimeException.class);
    StatusRuntimeException sre = (StatusRuntimeException) errObserver.error;
    assertThat(sre.getStatus().getCode()).isEqualTo(Status.Code.RESOURCE_EXHAUSTED);
    assertThat(sre.getTrailers().get(GrpcSupport.ERROR_REASON_KEY)).isEqualTo("MB_4291");
  }

  @Test
  void contextAndExecutionContextGrpcServicesShouldMapResponses() {
    MailboxFacade facade = mock(MailboxFacade.class);
    var recipient = mock(com.cimi.teams.org.api.TeamMemberDto.class);
    when(recipient.id()).thenReturn("agent-1");
    var assigned = mock(com.cimi.teams.task.api.TaskDto.class);
    when(assigned.id()).thenReturn("task-1");
    var approvals = mock(com.cimi.teams.approval.api.ApprovalFacade.class);
    var verification = mock(com.cimi.teams.approval.api.AcceptanceRecordDto.class);
    when(verification.taskId()).thenReturn("task-1");
    when(verification.artifactVersionIds()).thenReturn(List.of("v2", "v3"));
    when(verification.round()).thenReturn(2);
    when(approvals.findPendingVerification("team-1", "check"))
        .thenReturn(java.util.Optional.of(verification));
    var trigger = mock(MailboxItemDto.class);
    when(trigger.triggerRefType()).thenReturn("VERIFICATION");
    when(trigger.triggerRefId()).thenReturn("check");
    when(trigger.taskId()).thenReturn("task-1");
    ContextGrpcService ctxGrpc =
        new ContextGrpcService(
            facade,
            approvals,
            (task, member) ->
                "task-1".equals(task) && "agent-1".equals(member)
                    ? java.util.Optional.of(
                        new com.cimi.teams.task.api.Handoff(
                            "h", "person", member, "交接说明", "已核对", List.of("v1")))
                    : java.util.Optional.empty(),
            (team, task) -> {
              throw new AssertionError("Unrelated context must not load rework");
            },
            mock(com.cimi.teams.mailbox.application.ActivationSteering.class));
    ExecutionContextGrpcService execGrpc = new ExecutionContextGrpcService(facade);

    when(facade.getActivationContext("act-1", 2L, true))
        .thenReturn(
            new ActivationContextDto(
                true,
                "team-1",
                "TeamA",
                "conv-1",
                "LEADER_MANAGED",
                "rules",
                List.of("read_messages", "post_message"),
                recipient,
                List.of(),
                assigned,
                List.of(),
                List.of(trigger),
                null,
                20L,
                false));
    CapturingObserver<ActivationContext> ctxObs = new CapturingObserver<>();
    ctxGrpc.getActivationContext(
        GetActivationContextRequest.newBuilder()
            .setActivationId("act-1")
            .setFencingToken(2L)
            .setForceBootstrap(true)
            .build(),
        ctxObs);
    assertThat(ctxObs.values.get(0).getTriggers(0).getVerificationArtifactVersionIdsList())
        .containsExactly("v2", "v3");
    assertThat(ctxObs.values.get(0).getTriggers(0).getVerificationRound()).isEqualTo(2);
    assertThat(ctxObs.values.get(0).getBootstrap()).isTrue();
    assertThat(ctxObs.values.get(0).getTask().getHandoffSummary()).isEqualTo("交接说明");
    assertThat(ctxObs.values.get(0).getTask().getHandoffProgress()).isEqualTo("已核对");
    assertThat(ctxObs.values.get(0).getTask().getHandoffArtifactVersionIdsList())
        .containsExactly("v1");
    assertThat(ctxObs.values.get(0).getConsumedSeqAfter()).isEqualTo(20L);

    when(facade.issueMcpCredential("ms-1", "act-1", 2L))
        .thenReturn(new IssuedMcpEndpointDto("http://mcp/stream", "cimi_mcp_secret"));
    CapturingObserver<IssueMcpCredentialResponse> mcpObs = new CapturingObserver<>();
    execGrpc.issueMcpCredential(
        IssueMcpCredentialRequest.newBuilder()
            .setMemberSessionId("ms-1")
            .setActivationId("act-1")
            .setFencingToken(2L)
            .build(),
        mcpObs);
    assertThat(mcpObs.values.get(0).getMcpUrl()).isEqualTo("http://mcp/stream");
    assertThat(mcpObs.values.get(0).getCredential()).isEqualTo("cimi_mcp_secret");
  }

  @Test
  void activationPermissionControlAndReconcileGrpcServicesShouldWork() {
    MailboxFacade facade = mock(MailboxFacade.class);
    ActivationGrpcService actGrpc = new ActivationGrpcService(facade);
    PermissionGrpcService permGrpc = new PermissionGrpcService(facade);
    ReconcileGrpcService recGrpc =
        new ReconcileGrpcService(
            mock(com.cimi.teams.mailbox.application.WorkerProcesses.class), facade);
    RedisWorkerControlBus bus =
        new RedisWorkerControlBus(
            (org.springframework.data.redis.core.StringRedisTemplate) null, null);
    ControlGrpcService ctrlGrpc = new ControlGrpcService(bus);

    // StreamProgress
    CapturingObserver<StreamProgressResponse> spResp = new CapturingObserver<>();
    StreamObserver<ProgressEvent> spReq = actGrpc.streamProgress(spResp);
    spReq.onNext(
        ProgressEvent.newBuilder()
            .setActivationId("act-1")
            .setFencingToken(2L)
            .setSeq(5L)
            .setDraftId("d1")
            .setAttempt(1)
            .setTextDelta(TextDelta.newBuilder().setText("hello").build())
            .build());
    spReq.onCompleted();
    assertThat(spResp.values.get(0).getLastAcceptedSeq()).isEqualTo(5L);
    verify(facade)
        .recordStreamProgress(
            eq("act-1"),
            eq(2L),
            eq(5L),
            eq("d1"),
            eq(1),
            eq("STREAM_DELTA"),
            eq("hello"),
            any(),
            any(),
            any(),
            any(),
            any());

    // CompleteTurn
    when(facade.completeTurn(any())).thenReturn(new CompleteTurnResultDto("msg-1", 8L, false));
    CapturingObserver<CompleteTurnResponse> ctObs = new CapturingObserver<>();
    actGrpc.completeTurn(
        CompleteTurnRequest.newBuilder()
            .setActivationId("act-1")
            .setFencingToken(2L)
            .setOutcome("SUCCEEDED")
            .setUsage(Usage.newBuilder().setActiveExecMs(500L).build())
            .build(),
        ctObs);
    assertThat(ctObs.values.get(0).getFinalMessageId()).isEqualTo("msg-1");

    // PermissionService
    when(facade.requestPermission(any()))
        .thenReturn(
            new PermissionRequestResultDto("PENDING", null, null, "todo-9", NOW.plusMinutes(30)));
    CapturingObserver<RequestPermissionResponse> rpObs = new CapturingObserver<>();
    permGrpc.requestPermission(
        RequestPermissionRequest.newBuilder()
            .setActivationId("act-1")
            .setFencingToken(2L)
            .setToolCallId("tc-1")
            .setRulePatternHint("git *")
            .build(),
        rpObs);
    assertThat(rpObs.values.get(0).getStatus()).isEqualTo("PENDING");
    assertThat(rpObs.values.get(0).getTodoId()).isEqualTo("todo-9");

    when(facade.getPermissionDecision("act-1", 2L, "todo-9"))
        .thenReturn(new PermissionDecisionQueryResultDto("DECIDED", null, "VOIDED"));
    CapturingObserver<GetPermissionDecisionResponse> gpObs = new CapturingObserver<>();
    permGrpc.getPermissionDecision(
        GetPermissionDecisionRequest.newBuilder()
            .setActivationId("act-1")
            .setFencingToken(2L)
            .setTodoId("todo-9")
            .build(),
        gpObs);
    assertThat(gpObs.values.get(0).getSource()).isEqualTo("VOIDED");

    // ControlService WatchControls + RedisWorkerControlBus 本地路由
    AtomicReference<ControlCommand> receivedCmd = new AtomicReference<>();
    ctrlGrpc.watchControls(
        WatchControlsRequest.newBuilder().setWorkerId("w-ctrl").build(),
        new CapturingObserver<>() {
          @Override
          public void onNext(ControlCommand value) {
            super.onNext(value);
            receivedCmd.set(value);
          }
        });
    bus.publish(
        new ControlCommandDto(
            "cmd-1",
            "CANCEL_ACTIVATION",
            "w-ctrl",
            "act-1",
            "ms-1",
            "user",
            null,
            null,
            null,
            null));
    assertThat(receivedCmd.get()).isNotNull();
    assertThat(receivedCmd.get().getType()).isEqualTo("CANCEL_ACTIVATION");

    // ReconcileService ReportAlive
    when(facade.reconcileByReportAlive("w-ctrl", List.of("act-stale")))
        .thenReturn(new ReportAliveResultDto(List.of("act-stale"), 0));
    CapturingObserver<ReportAliveResponse> raObs = new CapturingObserver<>();
    recGrpc.reportAlive(
        ReportAliveRequest.newBuilder()
            .setWorkerId("w-ctrl")
            .addRunningActivationIds("act-stale")
            .build(),
        raObs);
    assertThat(raObs.values.get(0).getActivationIdsToAbortList()).containsExactly("act-stale");
  }

  private static class CapturingObserver<T> implements StreamObserver<T> {
    final List<T> values = new ArrayList<>();
    Throwable error;
    boolean completed;

    @Override
    public void onNext(T value) {
      values.add(value);
    }

    @Override
    public void onError(Throwable t) {
      this.error = t;
    }

    @Override
    public void onCompleted() {
      this.completed = true;
    }
  }
}
