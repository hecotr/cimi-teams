package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.contracts.worker.v1.GetPermissionDecisionRequest;
import com.cimi.teams.contracts.worker.v1.GetPermissionDecisionResponse;
import com.cimi.teams.contracts.worker.v1.PermissionServiceGrpc;
import com.cimi.teams.contracts.worker.v1.RequestPermissionRequest;
import com.cimi.teams.contracts.worker.v1.RequestPermissionResponse;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.PermissionDecisionQueryResultDto;
import com.cimi.teams.mailbox.api.PermissionRequestCommand;
import com.cimi.teams.mailbox.api.PermissionRequestResultDto;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

/**
 * Worker gRPC {@code PermissionService} 服务端实现（{@code RequestPermission} R21 / {@code
 * GetPermissionDecision} R17）。
 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class PermissionGrpcService extends PermissionServiceGrpc.PermissionServiceImplBase {

  private final MailboxFacade mailboxFacade;

  /**
   * 构造 Permission gRPC 服务。
   *
   * @param mailboxFacade Mailbox 门面服务
   */
  public PermissionGrpcService(MailboxFacade mailboxFacade) {
    this.mailboxFacade = mailboxFacade;
  }

  @Override
  public void requestPermission(
      RequestPermissionRequest request,
      StreamObserver<RequestPermissionResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          PermissionRequestResultDto result =
              mailboxFacade.requestPermission(
                  new PermissionRequestCommand(
                      request.getActivationId(),
                      request.getFencingToken(),
                      request.getToolCallId(),
                      request.getToolKind(),
                      request.getTitle(),
                      request.getArgsDigest(),
                      request.getOfferedOptionsList(),
                      request.getRulePatternHint()));
          RequestPermissionResponse.Builder builder =
              RequestPermissionResponse.newBuilder()
                  .setStatus(GrpcSupport.safe(result.status()))
                  .setDecision(GrpcSupport.safe(result.decision()))
                  .setSource(GrpcSupport.safe(result.source()))
                  .setTodoId(GrpcSupport.safe(result.todoId()));
          if (result.expiresAt() != null) {
            builder.setExpiresAt(GrpcSupport.toTimestamp(result.expiresAt()));
          }
          return builder.build();
        });
  }

  @Override
  public void getPermissionDecision(
      GetPermissionDecisionRequest request,
      StreamObserver<GetPermissionDecisionResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          PermissionDecisionQueryResultDto result =
              mailboxFacade.getPermissionDecision(
                  request.getActivationId(), request.getFencingToken(), request.getTodoId());
          return GetPermissionDecisionResponse.newBuilder()
              .setStatus(GrpcSupport.safe(result.status()))
              .setDecision(GrpcSupport.safe(result.decision()))
              .setSource(GrpcSupport.safe(result.source()))
              .build();
        });
  }
}
