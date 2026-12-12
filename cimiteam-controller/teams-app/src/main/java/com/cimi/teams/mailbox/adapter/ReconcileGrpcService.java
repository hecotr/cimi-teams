package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.contracts.worker.v1.ReconcileServiceGrpc;
import com.cimi.teams.contracts.worker.v1.ReportAliveRequest;
import com.cimi.teams.contracts.worker.v1.ReportAliveResponse;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.ReportAliveResultDto;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

/** Worker gRPC {@code ReconcileService} 服务端实现（{@code ReportAlive}，R20）。 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class ReconcileGrpcService extends ReconcileServiceGrpc.ReconcileServiceImplBase {

  private final MailboxFacade mailboxFacade;

  /**
   * 构造 Reconcile gRPC 服务。
   *
   * @param mailboxFacade Mailbox 门面服务
   */
  public ReconcileGrpcService(MailboxFacade mailboxFacade) {
    this.mailboxFacade = mailboxFacade;
  }

  @Override
  public void reportAlive(
      ReportAliveRequest request, StreamObserver<ReportAliveResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          ReportAliveResultDto result =
              mailboxFacade.reconcileByReportAlive(
                  request.getWorkerId(), request.getRunningActivationIdsList());
          return ReportAliveResponse.newBuilder()
              .addAllActivationIdsToAbort(result.activationIdsToAbort())
              .build();
        });
  }
}
