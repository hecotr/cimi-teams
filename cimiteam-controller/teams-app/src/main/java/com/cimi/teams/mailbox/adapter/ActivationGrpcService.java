package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.contracts.worker.v1.ActivationServiceGrpc;
import com.cimi.teams.contracts.worker.v1.CompleteTurnRequest;
import com.cimi.teams.contracts.worker.v1.CompleteTurnResponse;
import com.cimi.teams.contracts.worker.v1.PlanEntry;
import com.cimi.teams.contracts.worker.v1.ProgressEvent;
import com.cimi.teams.contracts.worker.v1.ReportRequest;
import com.cimi.teams.contracts.worker.v1.ReportResponse;
import com.cimi.teams.contracts.worker.v1.StreamProgressResponse;
import com.cimi.teams.contracts.worker.v1.ToolCall;
import com.cimi.teams.contracts.worker.v1.Usage;
import com.cimi.teams.mailbox.api.CompleteTurnCommand;
import com.cimi.teams.mailbox.api.CompleteTurnResultDto;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.platform.core.error.BizException;
import io.grpc.stub.StreamObserver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Worker gRPC {@code ActivationService} 服务端实现（{@code Report} / {@code StreamProgress} / {@code
 * CompleteTurn}）。
 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class ActivationGrpcService extends ActivationServiceGrpc.ActivationServiceImplBase {

  private static final Logger log = LoggerFactory.getLogger(ActivationGrpcService.class);

  private final MailboxFacade mailboxFacade;

  /**
   * 构造 Activation gRPC 服务。
   *
   * @param mailboxFacade Mailbox 门面服务
   */
  public ActivationGrpcService(MailboxFacade mailboxFacade) {
    this.mailboxFacade = mailboxFacade;
  }

  @Override
  public void report(ReportRequest request, StreamObserver<ReportResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          mailboxFacade.reportActivationState(
              request.getActivationId(),
              request.getFencingToken(),
              request.getStatusSeq(),
              request.getStatus(),
              request.getProviderSessionId(),
              GrpcSupport.fromTimestamp(request.getAt()));
          return ReportResponse.newBuilder().build();
        });
  }

  @Override
  public StreamObserver<ProgressEvent> streamProgress(
      StreamObserver<StreamProgressResponse> responseObserver) {
    AtomicLong lastAcceptedSeq = new AtomicLong(0L);
    return new StreamObserver<>() {
      @Override
      public void onNext(ProgressEvent event) {
        try {
          handleProgressEvent(event);
          lastAcceptedSeq.accumulateAndGet(event.getSeq(), Math::max);
        } catch (BizException ex) {
          responseObserver.onError(GrpcSupport.toGrpcException(ex));
        }
      }

      @Override
      public void onError(Throwable t) {
        log.warn("StreamProgress 客户端流异常中止: err={}", t.getMessage());
      }

      @Override
      public void onCompleted() {
        responseObserver.onNext(
            StreamProgressResponse.newBuilder().setLastAcceptedSeq(lastAcceptedSeq.get()).build());
        responseObserver.onCompleted();
      }
    };
  }

  @Override
  public void completeTurn(
      CompleteTurnRequest request, StreamObserver<CompleteTurnResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          Usage usage = request.hasUsage() ? request.getUsage() : Usage.getDefaultInstance();
          CompleteTurnCommand cmd =
              new CompleteTurnCommand(
                  request.getActivationId(),
                  request.getFencingToken(),
                  request.getOutcome(),
                  request.getStopReason(),
                  request.getFinalText(),
                  request.getRetryable(),
                  request.getErrorCode(),
                  request.getErrorMessage(),
                  usage.getInputTokens(),
                  usage.getOutputTokens(),
                  usage.getCachedTokens(),
                  usage.getDurationMs(),
                  usage.getActiveExecMs(),
                  usage.getWaitDurationMs(),
                  usage.getModel(),
                  request.getConsumedSeq(),
                  GrpcSupport.fromTimestamp(request.getEndedAt()),
                  request.getDraftId(),
                  request.getAttempt(),
                  request.getYieldKind());
          CompleteTurnResultDto result = mailboxFacade.completeTurn(cmd);
          return CompleteTurnResponse.newBuilder()
              .setFinalMessageId(GrpcSupport.safe(result.finalMessageId()))
              .setFinalMessageSeq(result.finalMessageSeq())
              .build();
        });
  }

  private void handleProgressEvent(ProgressEvent event) {
    switch (event.getEventCase()) {
      case TEXT_DELTA ->
          mailboxFacade.recordStreamProgress(
              event.getActivationId(),
              event.getFencingToken(),
              event.getSeq(),
              event.getDraftId(),
              event.getAttempt(),
              "STREAM_DELTA",
              event.getTextDelta().getText(),
              null,
              null,
              null,
              null,
              null);
      case TOOL_START, TOOL_UPDATE -> {
        ToolCall tool =
            event.getEventCase() == ProgressEvent.EventCase.TOOL_START
                ? event.getToolStart()
                : event.getToolUpdate();
        mailboxFacade.recordStreamProgress(
            event.getActivationId(),
            event.getFencingToken(),
            event.getSeq(),
            event.getDraftId(),
            event.getAttempt(),
            "STREAM_TOOL",
            null,
            tool.getToolCallId(),
            tool.getTitle(),
            tool.getKind(),
            tool.getStatus(),
            null);
      }
      case PLAN -> {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (PlanEntry entry : event.getPlan().getEntriesList()) {
          Map<String, Object> map = new LinkedHashMap<>();
          map.put("content", entry.getContent());
          map.put("status", entry.getStatus());
          map.put("priority", entry.getPriority());
          entries.add(map);
        }
        mailboxFacade.recordStreamProgress(
            event.getActivationId(),
            event.getFencingToken(),
            event.getSeq(),
            event.getDraftId(),
            event.getAttempt(),
            "STREAM_PLAN",
            null,
            null,
            null,
            null,
            null,
            entries);
      }
      default -> {
        // THOUGHT_DELTA 或空事件不向普通成员流式扇出
      }
    }
  }
}
