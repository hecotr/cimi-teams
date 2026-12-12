package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.contracts.worker.v1.AckControlRequest;
import com.cimi.teams.contracts.worker.v1.AckControlResponse;
import com.cimi.teams.contracts.worker.v1.ControlCommand;
import com.cimi.teams.contracts.worker.v1.ControlServiceGrpc;
import com.cimi.teams.contracts.worker.v1.PermissionDecisionPayload;
import com.cimi.teams.contracts.worker.v1.WatchControlsRequest;
import com.cimi.teams.mailbox.api.ControlCommandDto;
import com.cimi.teams.mailbox.infrastructure.WorkerControlBus;
import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Worker gRPC {@code ControlService} 服务端实现（{@code WatchControls} / {@code AckControl}，R17）。
 *
 * <p>订阅 {@link WorkerControlBus}（对应 Redis {@code ctl:worker:{workerId}} 频道），实时向 Worker
 * 推送取消执行、关闭会话与权限审批结果。
 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class ControlGrpcService extends ControlServiceGrpc.ControlServiceImplBase {

  private static final Logger log = LoggerFactory.getLogger(ControlGrpcService.class);

  private final WorkerControlBus workerControlBus;

  /**
   * 构造 Control gRPC 服务。
   *
   * @param workerControlBus Worker 控制命令总线
   */
  public ControlGrpcService(WorkerControlBus workerControlBus) {
    this.workerControlBus = workerControlBus;
  }

  @Override
  public void watchControls(
      WatchControlsRequest request, StreamObserver<ControlCommand> responseObserver) {
    String workerId = request.getWorkerId();
    if (workerId == null || workerId.isBlank()) {
      responseObserver.onError(
          Status.INVALID_ARGUMENT.withDescription("worker_id 不能为空").asRuntimeException());
      return;
    }
    AutoCloseable subscription =
        workerControlBus.subscribe(
            workerId,
            dto -> {
              synchronized (responseObserver) {
                responseObserver.onNext(toProtoCommand(dto));
              }
            });

    if (responseObserver instanceof ServerCallStreamObserver<ControlCommand> serverObserver) {
      serverObserver.setOnCancelHandler(
          () -> {
            try {
              subscription.close();
            } catch (Exception ex) {
              log.warn("关闭 Worker 控制流订阅失败: workerId={}, err={}", workerId, ex.getMessage());
            }
          });
    }
  }

  @Override
  public void ackControl(
      AckControlRequest request, StreamObserver<AckControlResponse> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          log.debug(
              "收到 Worker 控制命令确认: commandId={}, result={}, note={}",
              request.getCommandId(),
              request.getResult(),
              request.getNote());
          return AckControlResponse.newBuilder().build();
        });
  }

  static ControlCommand toProtoCommand(ControlCommandDto dto) {
    ControlCommand.Builder builder =
        ControlCommand.newBuilder()
            .setCommandId(GrpcSupport.safe(dto.commandId()))
            .setType(GrpcSupport.safe(dto.type()))
            .setActivationId(GrpcSupport.safe(dto.activationId()))
            .setMemberSessionId(GrpcSupport.safe(dto.memberSessionId()))
            .setReason(GrpcSupport.safe(dto.reason()));
    if ("PERMISSION_DECIDED".equalsIgnoreCase(dto.type())) {
      builder.setPermissionDecision(
          PermissionDecisionPayload.newBuilder()
              .setTodoId(GrpcSupport.safe(dto.todoId()))
              .setToolCallId(GrpcSupport.safe(dto.toolCallId()))
              .setDecision(GrpcSupport.safe(dto.permissionDecision()))
              .setSource(GrpcSupport.safe(dto.permissionSource()))
              .build());
    }
    return builder.build();
  }
}
