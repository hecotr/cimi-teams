package com.cimi.teams.platform.web.exception;

import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局 REST 异常处理器。
 *
 * <p>将平台业务异常、参数校验异常、乐观锁冲突、权限异常及未知系统异常统一转换为 {@link ApiResponse} 响应信封，对齐 {@code phase1-api.md §0.2} 与
 * {@code §20}。兜底异常处理仅在服务端记录完整 ERROR 日志，不向前端泄露内部异常堆栈或敏感信息。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private static final String DETAIL_FIELD_ERRORS = "fieldErrors";
  private static final String KEY_FIELD = "field";
  private static final String KEY_MESSAGE = "message";

  /**
   * 处理统一业务异常 {@link BizException}。
   *
   * @param ex 业务异常
   * @return 对应语义化 HTTP 状态码与 {@link ApiResponse} 错误体
   */
  @ExceptionHandler(BizException.class)
  public ResponseEntity<ApiResponse<Void>> handleBizException(BizException ex) {
    String traceId = currentTraceId();
    log.warn(
        "Business exception [code={}, traceId={}]: {}", ex.getCode(), traceId, ex.getMessage());
    return ResponseEntity.status(ex.getHttpStatus()).body(ApiResponse.error(ex, traceId));
  }

  /**
   * 处理请求体 Bean Validation 参数校验失败异常。
   *
   * @param ex 参数校验异常
   * @return HTTP 400 与 {@link CommonErrorCode#COMMON_4000} 错误体（含 {@code details.fieldErrors}）
   */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex) {
    List<Map<String, String>> fieldErrors =
        ex.getBindingResult().getFieldErrors().stream()
            .map(GlobalExceptionHandler::toFieldErrorMap)
            .toList();
    Map<String, Object> details = Map.of(DETAIL_FIELD_ERRORS, fieldErrors);
    return buildErrorResponse(
        CommonErrorCode.COMMON_4000, CommonErrorCode.COMMON_4000.defaultMessage(), details);
  }

  /**
   * 处理方法级参数约束校验失败异常（如 Query / Path 参数校验）。
   *
   * @param ex 约束违反异常
   * @return HTTP 400 与 {@link CommonErrorCode#COMMON_4000} 错误体（含 {@code details.fieldErrors}）
   */
  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(
      ConstraintViolationException ex) {
    List<Map<String, String>> fieldErrors =
        ex.getConstraintViolations().stream()
            .map(GlobalExceptionHandler::toConstraintErrorMap)
            .toList();
    Map<String, Object> details = Map.of(DETAIL_FIELD_ERRORS, fieldErrors);
    return buildErrorResponse(
        CommonErrorCode.COMMON_4000, CommonErrorCode.COMMON_4000.defaultMessage(), details);
  }

  /**
   * 处理 JSON 反序列化或请求体不可读异常。
   *
   * @param ex 请求体不可读异常
   * @return HTTP 400 与 {@link CommonErrorCode#COMMON_4000} 错误体
   */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ApiResponse<Void>> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex) {
    log.warn("Malformed HTTP request body [traceId={}]: {}", currentTraceId(), ex.getMessage());
    return buildErrorResponse(CommonErrorCode.COMMON_4000, "请求体格式错误", null);
  }

  /**
   * 处理乐观锁并发冲突异常。
   *
   * @param ex 乐观锁冲突异常
   * @return HTTP 409 与 {@link CommonErrorCode#COMMON_4090} 错误体
   */
  @ExceptionHandler(OptimisticLockingFailureException.class)
  public ResponseEntity<ApiResponse<Void>> handleOptimisticLockingFailure(
      OptimisticLockingFailureException ex) {
    log.warn("Optimistic locking conflict [traceId={}]: {}", currentTraceId(), ex.getMessage());
    return buildErrorResponse(
        CommonErrorCode.COMMON_4090, CommonErrorCode.COMMON_4090.defaultMessage(), null);
  }

  /**
   * 处理 Spring Security 拒绝访问异常。
   *
   * @param ex 访问拒绝异常
   * @return HTTP 403 与 {@link CommonErrorCode#COMMON_4030} 错误体
   */
  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
    log.warn("Access denied [traceId={}]: {}", currentTraceId(), ex.getMessage());
    return buildErrorResponse(
        CommonErrorCode.COMMON_4030, CommonErrorCode.COMMON_4030.defaultMessage(), null);
  }

  /**
   * 兜底处理未预期系统异常，仅记录服务端 ERROR 日志，不向外泄露内部细节。
   *
   * @param ex 未预期异常
   * @return HTTP 500 与 {@link CommonErrorCode#COMMON_5000} 错误体
   */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(Exception ex) {
    String traceId = currentTraceId();
    log.error("Unhandled system exception [traceId={}]", traceId, ex);
    return ResponseEntity.status(CommonErrorCode.COMMON_5000.httpStatus())
        .body(
            ApiResponse.error(
                CommonErrorCode.COMMON_5000,
                CommonErrorCode.COMMON_5000.defaultMessage(),
                traceId,
                null));
  }

  private ResponseEntity<ApiResponse<Void>> buildErrorResponse(
      CommonErrorCode errorCode, String message, Map<String, Object> details) {
    return ResponseEntity.status(errorCode.httpStatus())
        .body(ApiResponse.error(errorCode, message, currentTraceId(), details));
  }

  private static Map<String, String> toFieldErrorMap(FieldError fieldError) {
    Map<String, String> item = new LinkedHashMap<>();
    item.put(KEY_FIELD, fieldError.getField());
    item.put(
        KEY_MESSAGE,
        fieldError.getDefaultMessage() == null ? "参数不合法" : fieldError.getDefaultMessage());
    return item;
  }

  private static Map<String, String> toConstraintErrorMap(ConstraintViolation<?> violation) {
    Map<String, String> item = new LinkedHashMap<>();
    item.put(
        KEY_FIELD,
        violation.getPropertyPath() == null ? "" : violation.getPropertyPath().toString());
    item.put(KEY_MESSAGE, violation.getMessage() == null ? "参数不合法" : violation.getMessage());
    return item;
  }

  private static String currentTraceId() {
    RequestContext context = RequestContextHolder.getOrNull();
    return context == null ? null : context.traceId();
  }
}
