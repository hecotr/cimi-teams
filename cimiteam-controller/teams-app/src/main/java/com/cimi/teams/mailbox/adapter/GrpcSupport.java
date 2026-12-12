package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import com.google.protobuf.Timestamp;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** gRPC 服务层公共辅助工具：统一异常到 gRPC Status 映射（含错误码元数据头）与 Protobuf 时间戳转换。 */
final class GrpcSupport {

  private static final Logger log = LoggerFactory.getLogger(GrpcSupport.class);

  /** gRPC 错误码响应元数据键（对齐 phase1-api.md §18.1 / §20）。 */
  static final Metadata.Key<String> ERROR_REASON_KEY =
      Metadata.Key.of("x-teams-error-reason", Metadata.ASCII_STRING_MARSHALLER);

  private static final ZoneOffset BEIJING_OFFSET = ZoneOffset.ofHours(8);

  private GrpcSupport() {}

  /**
   * 统一执行一元 gRPC 调用并将结果或异常写入 {@link StreamObserver}。
   *
   * @param responseObserver 响应观察者
   * @param supplier 业务执行逻辑
   * @param <T> 响应类型
   */
  static <T> void executeUnary(StreamObserver<T> responseObserver, Supplier<T> supplier) {
    try {
      T response = supplier.get();
      responseObserver.onNext(response);
      responseObserver.onCompleted();
    } catch (BizException ex) {
      responseObserver.onError(toGrpcException(ex));
    } catch (RuntimeException ex) {
      log.error("gRPC 调用发生未预期异常", ex);
      responseObserver.onError(
          Status.INTERNAL.withDescription(ex.getMessage()).asRuntimeException());
    }
  }

  /**
   * 将平台 {@link BizException} 映射为标准 gRPC {@link StatusRuntimeException}，并在 Trailer 中附带业务错误码。
   *
   * @param ex 业务异常
   * @return gRPC 状态异常
   */
  static StatusRuntimeException toGrpcException(BizException ex) {
    String code = ex.getCode();
    Status status =
        switch (code) {
          case "MB_4091" -> Status.FAILED_PRECONDITION;
          case "MB_4092" -> Status.ALREADY_EXISTS;
          case "MB_4291", "GUARD_4291", "COMMON_4290" -> Status.RESOURCE_EXHAUSTED;
          case "MB_4221" -> Status.FAILED_PRECONDITION;
          case "COMMON_4000" -> Status.INVALID_ARGUMENT;
          case "COMMON_4040" -> Status.NOT_FOUND;
          case "COMMON_4030", "MCP_4031" -> Status.PERMISSION_DENIED;
          case "COMMON_4010" -> Status.UNAUTHENTICATED;
          default -> Status.INTERNAL;
        };
    Metadata trailers = new Metadata();
    trailers.put(ERROR_REASON_KEY, code);
    return status.withDescription("[" + code + "] " + ex.getMessage()).asRuntimeException(trailers);
  }

  /**
   * 将北京时间 {@link LocalDateTime} 转换为 Protobuf {@link Timestamp}。
   *
   * @param dateTime 本地时间（可为空）
   * @return Protobuf Timestamp，为空时返回默认实例
   */
  static Timestamp toTimestamp(LocalDateTime dateTime) {
    if (dateTime == null) {
      return Timestamp.getDefaultInstance();
    }
    Instant instant = dateTime.toInstant(BEIJING_OFFSET);
    return Timestamp.newBuilder()
        .setSeconds(instant.getEpochSecond())
        .setNanos(instant.getNano())
        .build();
  }

  /**
   * 将 Protobuf {@link Timestamp} 转换为北京时间 {@link LocalDateTime}。
   *
   * @param timestamp Protobuf 时间戳
   * @return 北京时间，空时间戳返回 {@code null}
   */
  static LocalDateTime fromTimestamp(Timestamp timestamp) {
    if (timestamp == null || (timestamp.getSeconds() == 0 && timestamp.getNanos() == 0)) {
      return null;
    }
    Instant instant = Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    return LocalDateTime.ofInstant(instant, AuditMetaObjectHandler.BEIJING_ZONE);
  }

  /**
   * 空值安全字符串转换。
   *
   * @param value 原字符串
   * @return 非空字符串
   */
  static String safe(String value) {
    return value == null ? "" : value;
  }
}
