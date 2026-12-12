package com.cimi.teams.platform.core.error;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 统一业务异常基类。
 *
 * <p>携带强类型 {@link ErrorCode}、面向调用方的错误提示以及可选的结构化扩展信息 {@code details}（如乐观锁冲突时的 {@code currentVersion}
 * 或字段校验错误 {@code fieldErrors}），由全局异常处理器转换为统一响应。
 */
public class BizException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final ErrorCode errorCode;
  private final Map<String, Object> details;

  /**
   * 使用错误码默认提示构造业务异常。
   *
   * @param errorCode 错误码，不能为空
   */
  public BizException(ErrorCode errorCode) {
    this(errorCode, null, null, null);
  }

  /**
   * 使用错误码与自定义提示构造业务异常。
   *
   * @param errorCode 错误码，不能为空
   * @param message 自定义提示信息，为空时回退到 {@link ErrorCode#defaultMessage()}
   */
  public BizException(ErrorCode errorCode, String message) {
    this(errorCode, message, null, null);
  }

  /**
   * 使用错误码与原始异常构造业务异常。
   *
   * @param errorCode 错误码，不能为空
   * @param cause 原始异常
   */
  public BizException(ErrorCode errorCode, Throwable cause) {
    this(errorCode, null, null, cause);
  }

  /**
   * 使用错误码、自定义提示与扩展详情构造业务异常。
   *
   * @param errorCode 错误码，不能为空
   * @param message 自定义提示信息，为空时回退到 {@link ErrorCode#defaultMessage()}
   * @param details 扩展详情，构造时做不可变防御性拷贝
   */
  public BizException(ErrorCode errorCode, String message, Map<String, Object> details) {
    this(errorCode, message, details, null);
  }

  /**
   * 完整构造方法。
   *
   * @param errorCode 错误码，不能为空
   * @param message 自定义提示信息，为空时回退到 {@link ErrorCode#defaultMessage()}
   * @param details 扩展详情，构造时做不可变防御性拷贝
   * @param cause 原始异常
   */
  public BizException(
      ErrorCode errorCode, String message, Map<String, Object> details, Throwable cause) {
    super(resolveMessage(errorCode, message), cause);
    this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
    if (details == null || details.isEmpty()) {
      this.details = Collections.emptyMap();
    } else {
      this.details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }
  }

  private static String resolveMessage(ErrorCode errorCode, String message) {
    Objects.requireNonNull(errorCode, "errorCode must not be null");
    if (message == null || message.isBlank()) {
      return errorCode.defaultMessage();
    }
    return message;
  }

  /**
   * 获取错误码对象。
   *
   * @return 错误码对象
   */
  public ErrorCode getErrorCode() {
    return errorCode;
  }

  /**
   * 获取错误码字符串。
   *
   * @return 错误码字符串
   */
  public String getCode() {
    return errorCode.code();
  }

  /**
   * 获取语义化 HTTP 状态码。
   *
   * @return HTTP 状态码
   */
  public int getHttpStatus() {
    return errorCode.httpStatus();
  }

  /**
   * 获取不可变的扩展详情映射。
   *
   * @return 不可变详情映射，无详情时为空映射
   */
  public Map<String, Object> getDetails() {
    return details;
  }
}
