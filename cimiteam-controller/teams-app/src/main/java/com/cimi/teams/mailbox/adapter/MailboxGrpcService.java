package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.contracts.worker.v1.AckBatchRequest;
import com.cimi.teams.contracts.worker.v1.AckBatchResponse;
import com.cimi.teams.contracts.worker.v1.AgentRuntimeConfig;
import com.cimi.teams.contracts.worker.v1.ClaimBatchRequest;
import com.cimi.teams.contracts.worker.v1.ClaimBatchResponse;
import com.cimi.teams.contracts.worker.v1.MailboxItem;
import com.cimi.teams.contracts.worker.v1.MailboxServiceGrpc;
import com.cimi.teams.contracts.worker.v1.MemberSessionInfo;
import com.cimi.teams.contracts.worker.v1.ReleaseLeaseRequest;
import com.cimi.teams.contracts.worker.v1.ReleaseLeaseResponse;
import com.cimi.teams.contracts.worker.v1.RenewLeaseRequest;
import com.cimi.teams.contracts.worker.v1.RenewLeaseResponse;
import com.cimi.teams.mailbox.api.AckBatchResultDto;
import com.cimi.teams.mailbox.api.ClaimBatchResultDto;
import com.cimi.teams.mailbox.api.ItemAckCommand;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.MailboxItemDto;
import io.grpc.stub.StreamObserver;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Worker gRPC {@code MailboxService} 服务端实现（{@code ClaimBatch} / {@code RenewLease} / {@code
 * ReleaseLease} / {@code AckBatch}）。
 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class MailboxGrpcService extends MailboxServiceGrpc.MailboxServiceImplBase {

  private final MailboxFacade mailboxFacade;

  /**
   * 构造 Mailbox gRPC 服务。
   *
   * @param mailboxFacade Mailbox 门面服务
   */
  public MailboxGrpcService(MailboxFacade mailboxFacade) {
    this.mailboxFacade = mailboxFacade;
  }

  @Override
  public void claimBatch(
      ClaimBatchRequest request, StreamObserver<ClaimBatchResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          ClaimBatchResultDto result =
              mailboxFacade.claimBatch(
                  request.getMemberSessionId(), request.getWorkerId(), request.getMaxItems());
          if (result.isEmpty()) {
            return ClaimBatchResponse.newBuilder().build();
          }
          ClaimBatchResponse.Builder builder =
              ClaimBatchResponse.newBuilder()
                  .setActivationId(GrpcSupport.safe(result.activationId()))
                  .setRequestId(GrpcSupport.safe(result.requestId()))
                  .setFencingToken(result.fencingToken())
                  .setLeaseExpiresAt(GrpcSupport.toTimestamp(result.leaseExpiresAt()))
                  .setDraftId(GrpcSupport.safe(result.draftId()))
                  .setAttempt(result.attempt())
                  .setSession(
                      MemberSessionInfo.newBuilder()
                          .setMemberSessionId(GrpcSupport.safe(result.memberSessionId()))
                          .setTeamSessionId(GrpcSupport.safe(result.teamSessionId()))
                          .setTeamMemberId(GrpcSupport.safe(result.teamMemberId()))
                          .setMemberDisplayName(GrpcSupport.safe(result.memberDisplayName()))
                          .setProviderCode(GrpcSupport.safe(result.providerCode()))
                          .setProviderSessionId(GrpcSupport.safe(result.providerSessionId()))
                          .setWorkspaceRootPath(GrpcSupport.safe(result.workspaceRootPath()))
                          .setAgentConfig(
                              AgentRuntimeConfig.newBuilder()
                                  .setAgentDefinitionId(
                                      GrpcSupport.safe(result.agentDefinitionId()))
                                  .setVersionNo(result.agentVersionNo())
                                  .setModel(GrpcSupport.safe(result.model()))
                                  .setInstructions(GrpcSupport.safe(result.instructions()))
                                  .setAutoPostOutput(true)
                                  .build())
                          .build());
          for (MailboxItemDto item : result.items()) {
            builder.addItems(
                MailboxItem.newBuilder()
                    .setItemId(GrpcSupport.safe(item.id()))
                    .setTriggerType(GrpcSupport.safe(item.triggerType()))
                    .setTriggerRefType(GrpcSupport.safe(item.triggerRefType()))
                    .setTriggerRefId(GrpcSupport.safe(item.triggerRefId()))
                    .setTaskId(GrpcSupport.safe(item.taskId()))
                    .setPriority(item.priority())
                    .setChainDepth(item.chainDepth())
                    .build());
          }
          return builder.build();
        });
  }

  @Override
  public void renewLease(
      RenewLeaseRequest request, StreamObserver<RenewLeaseResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          LocalDateTime expiresAt =
              mailboxFacade.renewLease(
                  request.getMemberSessionId(),
                  request.getActivationId(),
                  request.getFencingToken());
          return RenewLeaseResponse.newBuilder()
              .setLeaseExpiresAt(GrpcSupport.toTimestamp(expiresAt))
              .build();
        });
  }

  @Override
  public void releaseLease(
      ReleaseLeaseRequest request, StreamObserver<ReleaseLeaseResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          mailboxFacade.releaseLease(
              request.getMemberSessionId(),
              request.getActivationId(),
              request.getFencingToken(),
              request.getReason());
          return ReleaseLeaseResponse.newBuilder().build();
        });
  }

  @Override
  public void ackBatch(AckBatchRequest request, StreamObserver<AckBatchResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          List<ItemAckCommand> acks =
              request.getAcksList().stream()
                  .map(a -> new ItemAckCommand(a.getItemId(), a.getResult(), a.getNote()))
                  .toList();
          AckBatchResultDto result =
              mailboxFacade.ackBatch(request.getActivationId(), request.getFencingToken(), acks);
          return AckBatchResponse.newBuilder().setHasMoreReady(result.hasMoreReady()).build();
        });
  }
}
