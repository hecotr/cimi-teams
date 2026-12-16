package com.cimi.teams.platform.observability;

import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * 跨 MQ / gRPC / WebSocket 边界的链路追踪上下文传播工具类。
 *
 * <p>优先解析与注入标准 W3C {@code traceparent}（格式 {@code 00-<32hex-traceId>-<16hex-spanId>-<2hex-flags>}），
 * 并提供 {@code X-Trace-Id} 兜底提取与注入，同时与 SLF4J {@link MDC} 的 {@code traceId} 字段保持同步。
 */
public final class TraceContextPropagator {

  /** W3C Trace Context 标准头名。 */
  public static final String HEADER_TRACEPARENT = "traceparent";

  /** 兜底链路追踪头名。 */
  public static final String HEADER_TRACE_ID = "X-Trace-Id";

  /** W3C traceparent 版本号。 */
  private static final String W3C_VERSION = "00";

  /** W3C traceparent 采样标志位（默认开启采样）。 */
  private static final String W3C_FLAGS_SAMPLED = "01";

  /** 合法 32 位全零 traceId（W3C 规范明确非法）。 */
  private static final String ALL_ZERO_TRACE_ID = "00000000000000000000000000000000";

  /** 合法 16 位全零 spanId（W3C 规范明确非法）。 */
  private static final String ALL_ZERO_SPAN_ID = "0000000000000000";

  /** Span ID 长度（16 位小写十六进制字符）。 */
  private static final int SPAN_ID_LENGTH = 16;

  private static final Pattern TRACEPARENT_PATTERN =
      Pattern.compile("^([0-9a-f]{2})-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})$");

  private static final int GROUP_TRACE_ID = 2;
  private static final int GROUP_SPAN_ID = 3;

  private TraceContextPropagator() {
    throw new UnsupportedOperationException("Utility class cannot be instantiated");
  }

  /**
   * 从消息头映射中提取 {@code traceId}：优先解析合法 W3C {@code traceparent}，失败或缺失时回退到 {@code X-Trace-Id}。
   *
   * @param headers 传输头映射（键名匹配不区分大小写）
   * @return 提取到的 {@code traceId}，不存在时返回 {@link Optional#empty()}
   */
  public static Optional<String> extractTraceId(Map<String, String> headers) {
    if (headers == null || headers.isEmpty()) {
      return Optional.empty();
    }
    Optional<String> fromTraceparent =
        findHeaderIgnoreCase(headers, HEADER_TRACEPARENT)
            .flatMap(TraceContextPropagator::parseTraceparentTraceId);
    if (fromTraceparent.isPresent()) {
      return fromTraceparent;
    }
    return findHeaderIgnoreCase(headers, HEADER_TRACE_ID)
        .map(String::trim)
        .filter(value -> !value.isEmpty());
  }

  /**
   * 从传输头提取 {@code traceId}（不存在时自动生成 32 位十六进制 ID）并写入 SLF4J {@link MDC}。
   *
   * @param headers 传输头映射
   * @return 实际绑定到 MDC 的 {@code traceId}
   */
  public static String extractAndBindMdc(Map<String, String> headers) {
    String traceId = extractTraceId(headers).orElseGet(IdGenerator::nextId);
    MDC.put(RequestContextHolder.MDC_TRACE_ID, traceId);
    return traceId;
  }

  /**
   * 将当前上下文的 {@code traceId} 注入到目标传输头（同时写入 {@code X-Trace-Id} 与标准 W3C {@code traceparent}）。
   *
   * <p>解析优先级：{@link RequestContextHolder} -> SLF4J {@link MDC} -> 自动生成新 ID。
   *
   * @param targetHeaders 目标可变传输头映射，不能为空
   * @return 实际注入的 {@code traceId}
   */
  public static String inject(Map<String, String> targetHeaders) {
    String traceId = resolveCurrentTraceId();
    return inject(targetHeaders, traceId);
  }

  /**
   * 将指定的 {@code traceId} 注入到目标传输头。
   *
   * @param targetHeaders 目标可变传输头映射，不能为空
   * @param traceId 链路追踪 ID（为空白时自动回退到当前上下文或新生成）
   * @return 实际注入的 {@code traceId}
   */
  public static String inject(Map<String, String> targetHeaders, String traceId) {
    Objects.requireNonNull(targetHeaders, "targetHeaders must not be null");
    String effectiveTraceId =
        (traceId == null || traceId.isBlank()) ? resolveCurrentTraceId() : traceId.trim();
    targetHeaders.put(HEADER_TRACE_ID, effectiveTraceId);
    String normalized = effectiveTraceId.toLowerCase(Locale.ROOT);
    if (IdGenerator.isValidId(normalized) && !ALL_ZERO_TRACE_ID.equals(normalized)) {
      String spanId = IdGenerator.nextId().substring(0, SPAN_ID_LENGTH);
      targetHeaders.put(HEADER_TRACEPARENT, formatTraceparent(normalized, spanId));
    }
    return effectiveTraceId;
  }

  /**
   * 在提取并绑定 {@code traceId} 到 MDC 的作用域内执行无返回值任务，结束后自动恢复原 MDC 状态防止线程池串号。
   *
   * @param headers 传输头映射
   * @param action 待执行逻辑，不能为空
   */
  public static void runWithExtractedTrace(Map<String, String> headers, Runnable action) {
    Objects.requireNonNull(action, "action must not be null");
    String previousTraceId = MDC.get(RequestContextHolder.MDC_TRACE_ID);
    extractAndBindMdc(headers);
    try {
      action.run();
    } finally {
      restoreMdcTraceId(previousTraceId);
    }
  }

  /**
   * 在提取并绑定 {@code traceId} 到 MDC 的作用域内执行有返回值任务，结束后自动恢复原 MDC 状态。
   *
   * @param headers 传输头映射
   * @param supplier 待执行逻辑，不能为空
   * @param <T> 返回值类型
   * @return 执行结果
   */
  public static <T> T callWithExtractedTrace(Map<String, String> headers, Supplier<T> supplier) {
    Objects.requireNonNull(supplier, "supplier must not be null");
    String previousTraceId = MDC.get(RequestContextHolder.MDC_TRACE_ID);
    extractAndBindMdc(headers);
    try {
      return supplier.get();
    } finally {
      restoreMdcTraceId(previousTraceId);
    }
  }

  /**
   * 解析标准 W3C {@code traceparent} 头并提取 32 位小写十六进制 {@code traceId}。
   *
   * @param traceparent W3C traceparent 字符串
   * @return 合法时返回 {@code traceId}，否则返回 {@link Optional#empty()}
   */
  public static Optional<String> parseTraceparentTraceId(String traceparent) {
    if (traceparent == null || traceparent.isBlank()) {
      return Optional.empty();
    }
    Matcher matcher = TRACEPARENT_PATTERN.matcher(traceparent.trim().toLowerCase(Locale.ROOT));
    if (!matcher.matches()) {
      return Optional.empty();
    }
    String traceId = matcher.group(GROUP_TRACE_ID);
    String spanId = matcher.group(GROUP_SPAN_ID);
    if (ALL_ZERO_TRACE_ID.equals(traceId) || ALL_ZERO_SPAN_ID.equals(spanId)) {
      return Optional.empty();
    }
    return Optional.of(traceId);
  }

  /**
   * 构造标准 W3C {@code traceparent} 字符串。
   *
   * @param traceId 32 位小写十六进制 traceId
   * @param spanId 16 位小写十六进制 spanId
   * @return 标准 W3C traceparent 字符串
   */
  public static String formatTraceparent(String traceId, String spanId) {
    return W3C_VERSION + "-" + traceId + "-" + spanId + "-" + W3C_FLAGS_SAMPLED;
  }

  private static String resolveCurrentTraceId() {
    Optional<String> fromContext =
        RequestContextHolder.get()
            .map(RequestContext::traceId)
            .filter(id -> id != null && !id.isBlank());
    if (fromContext.isPresent()) {
      return fromContext.get();
    }
    String fromMdc = MDC.get(RequestContextHolder.MDC_TRACE_ID);
    if (fromMdc != null && !fromMdc.isBlank()) {
      return fromMdc;
    }
    return IdGenerator.nextId();
  }

  private static Optional<String> findHeaderIgnoreCase(
      Map<String, String> headers, String targetKey) {
    for (Map.Entry<String, String> entry : headers.entrySet()) {
      if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(targetKey)) {
        return Optional.ofNullable(entry.getValue());
      }
    }
    return Optional.empty();
  }

  private static void restoreMdcTraceId(String previousTraceId) {
    if (previousTraceId == null || previousTraceId.isBlank()) {
      MDC.remove(RequestContextHolder.MDC_TRACE_ID);
    } else {
      MDC.put(RequestContextHolder.MDC_TRACE_ID, previousTraceId);
    }
  }
}
