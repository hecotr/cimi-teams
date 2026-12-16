package com.cimi.teams.platform.messaging.envelope;

import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 统一跨模块与 Kafka 异步事件信封（不可变记录）。
 *
 * <p>对齐事件契约（{@code contracts/events/*.schema.json}）：统一携带 32 位小写十六进制 {@code eventId}、事件类型 {@code
 * eventType}、模式版本 {@code schemaVersion}（默认 {@value #DEFAULT_SCHEMA_VERSION}）、北京时间发生时间 {@code
 * occurredAt}（{@code +08:00}）、聚合根元数据、因果/链路关联 ID 及业务载荷 {@code data}。
 *
 * @param eventId 全局唯一事件 ID（32 位小写无横线十六进制 UUID）
 * @param eventType 事件类型标识（例如 {@code mailbox.ready}、{@code message.created}）
 * @param schemaVersion 事件模式版本号，默认 {@value #DEFAULT_SCHEMA_VERSION}
 * @param occurredAt 事件发生时间（北京时间 {@code +08:00}）
 * @param aggregateType 聚合根类型（例如 {@code MEMBER_SESSION}、{@code CONVERSATION}）
 * @param aggregateId 聚合根 ID
 * @param causationId 触发当前事件的因果 ID（可选）
 * @param correlationId 跨服务链路追踪关联 ID（可选，默认从 {@link RequestContextHolder} 提取）
 * @param data 事件业务载荷
 * @param <T> 载荷类型
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventEnvelope<T>(
    String eventId,
    String eventType,
    String schemaVersion,
    OffsetDateTime occurredAt,
    String aggregateType,
    String aggregateId,
    String causationId,
    String correlationId,
    T data) {

  /** 默认事件模式版本。 */
  public static final String DEFAULT_SCHEMA_VERSION = "1.0";

  /** 北京时间时区偏移（UTC+8）。 */
  public static final ZoneOffset BEIJING_OFFSET = ZoneOffset.ofHours(8);

  /** 紧凑构造器：校验必填字段与 32 位小写十六进制 {@code eventId} 规范，填充默认值。 */
  public EventEnvelope {
    if (eventId == null || eventId.isBlank()) {
      eventId = IdGenerator.nextId();
    } else if (!IdGenerator.isValidId(eventId)) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "eventId 必须为 32 位小写十六进制 UUID: " + eventId);
    }
    if (eventType == null || eventType.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "eventType 不能为空");
    }
    if (schemaVersion == null || schemaVersion.isBlank()) {
      schemaVersion = DEFAULT_SCHEMA_VERSION;
    }
    if (occurredAt == null) {
      occurredAt = OffsetDateTime.now(BEIJING_OFFSET);
    }
    if (aggregateType == null || aggregateType.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "aggregateType 不能为空");
    }
    if (aggregateId == null || aggregateId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "aggregateId 不能为空");
    }
    if (data == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "事件载荷 data 不能为空");
    }
  }

  /**
   * 构造默认版本（{@value #DEFAULT_SCHEMA_VERSION}）的事件信封，自动生成 {@code eventId} 并从当前请求上下文提取 {@code
   * correlationId}。
   *
   * @param eventType 事件类型
   * @param aggregateType 聚合根类型
   * @param aggregateId 聚合根 ID
   * @param data 业务载荷
   * @param <T> 载荷类型
   * @return 不可变事件信封
   */
  public static <T> EventEnvelope<T> of(
      String eventType, String aggregateType, String aggregateId, T data) {
    return of(eventType, aggregateType, aggregateId, null, currentTraceId(), data);
  }

  /**
   * 构造携带显式因果 ID 与链路关联 ID 的默认版本事件信封。
   *
   * @param eventType 事件类型
   * @param aggregateType 聚合根类型
   * @param aggregateId 聚合根 ID
   * @param causationId 因果 ID（可为 {@code null}）
   * @param correlationId 链路关联 ID（可为 {@code null}）
   * @param data 业务载荷
   * @param <T> 载荷类型
   * @return 不可变事件信封
   */
  public static <T> EventEnvelope<T> of(
      String eventType,
      String aggregateType,
      String aggregateId,
      String causationId,
      String correlationId,
      T data) {
    return of(
        eventType,
        DEFAULT_SCHEMA_VERSION,
        aggregateType,
        aggregateId,
        causationId,
        correlationId,
        data);
  }

  /**
   * 构造指定模式版本的事件信封。
   *
   * @param eventType 事件类型
   * @param schemaVersion 模式版本号
   * @param aggregateType 聚合根类型
   * @param aggregateId 聚合根 ID
   * @param causationId 因果 ID（可为 {@code null}）
   * @param correlationId 链路关联 ID（可为 {@code null}）
   * @param data 业务载荷
   * @param <T> 载荷类型
   * @return 不可变事件信封
   */
  public static <T> EventEnvelope<T> of(
      String eventType,
      String schemaVersion,
      String aggregateType,
      String aggregateId,
      String causationId,
      String correlationId,
      T data) {
    return new EventEnvelope<>(
        IdGenerator.nextId(),
        eventType,
        schemaVersion,
        OffsetDateTime.now(BEIJING_OFFSET),
        aggregateType,
        aggregateId,
        causationId,
        correlationId,
        data);
  }

  private static String currentTraceId() {
    RequestContext context = RequestContextHolder.getOrNull();
    return context == null ? null : context.traceId();
  }
}
