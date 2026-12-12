package com.cimi.teams.platform.core.response;

import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.ErrorCode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 统一对外响应信封。
 *
 * <p>严格对齐 {@code phase1-api.md §0.2}：成功时 {@code code="OK"}、{@code message="success"}；失败时返回分段错误码、
 * 提示消息、链路追踪 ID 以及可选的扩展详情 {@code details}，时间戳统一采用北京时间偏移（{@code +08:00}）。
 *
 * @param code 响应状态码，成功为 {@value #SUCCESS_CODE}，失败为分段错误码
 * @param message 提示消息
 * @param data 业务数据载体，失败时为 {@code null}
 * @param traceId 链路追踪 ID
 * @param details 失败时的结构化扩展信息，成功或无详情时为 {@code null}
 * @param timestamp 响应生成时间（北京时间 {@code +08:00}）
 * @param <T> 业务数据类型
 */
public record ApiResponse<T>(
    String code,
    String message,
    T data,
    String traceId,
    Map<String, Object> details,
    OffsetDateTime timestamp) {

  /** 成功响应码常量。 */
  public static final String SUCCESS_CODE = "OK";

  /** 成功响应默认消息常量。 */
  public static final String SUCCESS_MESSAGE = "success";

  /** 北京时间时区偏移（UTC+8）。 */
  public static final ZoneOffset BEIJING_OFFSET = ZoneOffset.ofHours(8);

  /** 紧凑构造器：保证 {@code details} 不可变且 {@code timestamp} 非空。 */
  public ApiResponse {
    Objects.requireNonNull(code, "code must not be null");
    if (details != null) {
      details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }
    if (timestamp == null) {
      timestamp = OffsetDateTime.now(BEIJING_OFFSET);
    }
  }

  /**
   * 构造携带业务数据的成功响应，自动从 {@link RequestContextHolder} 读取 {@code traceId}。
   *
   * @param data 业务数据
   * @param <T> 数据类型
   * @return 成功响应对象
   */
  public static <T> ApiResponse<T> ok(T data) {
    return ok(data, currentTraceId());
  }

  /**
   * 构造携带业务数据与显式 {@code traceId} 的成功响应。
   *
   * @param data 业务数据
   * @param traceId 链路追踪 ID
   * @param <T> 数据类型
   * @return 成功响应对象
   */
  public static <T> ApiResponse<T> ok(T data, String traceId) {
    return new ApiResponse<>(
        SUCCESS_CODE, SUCCESS_MESSAGE, data, traceId, null, OffsetDateTime.now(BEIJING_OFFSET));
  }

  /**
   * 构造无数据的成功响应。
   *
   * @return 成功响应对象
   */
  public static ApiResponse<Void> ok() {
    return ok(null, currentTraceId());
  }

  /**
   * 构造失败响应。
   *
   * @param code 分段错误码
   * @param message 错误提示
   * @param traceId 链路追踪 ID
   * @param <T> 数据类型
   * @return 失败响应对象
   */
  public static <T> ApiResponse<T> error(String code, String message, String traceId) {
    return error(code, message, traceId, null);
  }

  /**
   * 构造携带扩展详情的失败响应。
   *
   * @param code 分段错误码
   * @param message 错误提示
   * @param traceId 链路追踪 ID
   * @param details 扩展详情，为空时置为 {@code null}
   * @param <T> 数据类型
   * @return 失败响应对象
   */
  public static <T> ApiResponse<T> error(
      String code, String message, String traceId, Map<String, Object> details) {
    Map<String, Object> normalizedDetails = (details == null || details.isEmpty()) ? null : details;
    return new ApiResponse<>(
        code, message, null, traceId, normalizedDetails, OffsetDateTime.now(BEIJING_OFFSET));
  }

  /**
   * 根据 {@link ErrorCode} 构造失败响应。
   *
   * @param errorCode 错误码枚举
   * @param message 自定义提示，为空时使用默认提示
   * @param traceId 链路追踪 ID
   * @param details 扩展详情
   * @param <T> 数据类型
   * @return 失败响应对象
   */
  public static <T> ApiResponse<T> error(
      ErrorCode errorCode, String message, String traceId, Map<String, Object> details) {
    Objects.requireNonNull(errorCode, "errorCode must not be null");
    String resolvedMessage =
        (message == null || message.isBlank()) ? errorCode.defaultMessage() : message;
    return error(errorCode.code(), resolvedMessage, traceId, details);
  }

  /**
   * 根据 {@link BizException} 构造失败响应。
   *
   * @param exception 业务异常
   * @param traceId 链路追踪 ID
   * @param <T> 数据类型
   * @return 失败响应对象
   */
  public static <T> ApiResponse<T> error(BizException exception, String traceId) {
    Objects.requireNonNull(exception, "exception must not be null");
    return error(exception.getCode(), exception.getMessage(), traceId, exception.getDetails());
  }

  /**
   * 判断本次响应是否成功。
   *
   * @return {@code code} 等于 {@value #SUCCESS_CODE} 时返回 {@code true}
   */
  public boolean isSuccess() {
    return Objects.equals(SUCCESS_CODE, code);
  }

  private static String currentTraceId() {
    RequestContext context = RequestContextHolder.getOrNull();
    return context == null ? null : context.traceId();
  }
}
