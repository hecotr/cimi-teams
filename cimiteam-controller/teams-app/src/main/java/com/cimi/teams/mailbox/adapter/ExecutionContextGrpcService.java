package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.contracts.worker.v1.ExecutionContextServiceGrpc;
import com.cimi.teams.contracts.worker.v1.IssueMcpCredentialRequest;
import com.cimi.teams.contracts.worker.v1.IssueMcpCredentialResponse;
import com.cimi.teams.mailbox.api.IssuedMcpEndpointDto;
import com.cimi.teams.mailbox.api.MailboxFacade;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

/** Worker gRPC {@code ExecutionContextService} 服务端实现（{@code IssueMcpCredential}，R24）。 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class ExecutionContextGrpcService
    extends ExecutionContextServiceGrpc.ExecutionContextServiceImplBase {

  private final MailboxFacade mailboxFacade;

  /**
   * 构造 ExecutionContext gRPC 服务。
   *
   * @param mailboxFacade Mailbox 门面服务
   */
  public ExecutionContextGrpcService(MailboxFacade mailboxFacade) {
    this.mailboxFacade = mailboxFacade;
  }

  @Override
  public void issueMcpCredential(
      IssueMcpCredentialRequest request,
      StreamObserver<IssueMcpCredentialResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          IssuedMcpEndpointDto issued =
              mailboxFacade.issueMcpCredential(
                  request.getMemberSessionId(),
                  request.getActivationId(),
                  request.getFencingToken());
          return IssueMcpCredentialResponse.newBuilder()
              .setMcpUrl(GrpcSupport.safe(issued.mcpUrl()))
              .setCredential(GrpcSupport.safe(issued.credential()))
              .build();
        });
  }
}
