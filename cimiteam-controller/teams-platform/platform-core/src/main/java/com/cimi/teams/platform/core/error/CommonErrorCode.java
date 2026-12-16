package com.cimi.teams.platform.core.error;

/**
 * 平台通用错误码枚举（{@code COMMON_*} 分段）。
 *
 * <p>与 {@code phase1-api.md §20} 保持严格对齐，供所有平台基础模块与业务模块共用。
 */
public enum CommonErrorCode implements ErrorCode {

  /** 参数校验失败，{@code details.fieldErrors} 给出字段错误。 */
  COMMON_4000(400, "参数校验失败"),

  /** 未登录或令牌过期。 */
  COMMON_4010(401, "未登录或令牌过期"),

  /** 无权限。 */
  COMMON_4030(403, "无权限"),

  /** 资源不存在。 */
  COMMON_4040(404, "资源不存在"),

  /** 乐观锁版本冲突，{@code details.currentVersion} 给出当前版本。 */
  COMMON_4090(409, "版本冲突"),

  /** 资源状态冲突。 */
  COMMON_4091(409, "资源状态冲突"),

  /** 幂等键已被不同请求使用（含 {@code clientMsgId} 跨会话命中）。 */
  COMMON_4092(409, "幂等键已被不同请求使用"),

  /** 业务规则不允许该操作（如非法状态转换、守卫未通过、表达式求值失败）。 */
  COMMON_4221(422, "业务规则不允许该操作"),

  /** 请求过于频繁。 */
  COMMON_4290(429, "请求过于频繁"),

  /** 服务内部错误。 */
  COMMON_5000(500, "服务内部错误"),

  /** 依赖服务不可用（文件管理、AI 网关等）。 */
  COMMON_5030(503, "依赖服务不可用");

  private final int httpStatus;
  private final String defaultMessage;

  CommonErrorCode(int httpStatus, String defaultMessage) {
    this.httpStatus = httpStatus;
    this.defaultMessage = defaultMessage;
  }

  @Override
  public String code() {
    return name();
  }

  @Override
  public int httpStatus() {
    return httpStatus;
  }

  @Override
  public String defaultMessage() {
    return defaultMessage;
  }
}
