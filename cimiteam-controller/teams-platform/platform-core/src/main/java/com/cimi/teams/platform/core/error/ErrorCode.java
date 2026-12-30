package com.cimi.teams.platform.core.error;

/**
 * 统一错误码契约接口。
 *
 * <p>错误码遵循 {@code 模块_HTTP状态码+序号} 命名规范，所有通用错误码与业务错误码枚举均实现本接口。
 */
public interface ErrorCode {

  /**
   * 获取错误码字符串（例如 {@code COMMON_4090}、{@code TASK_4091}）。
   *
   * @return 错误码标识
   */
  String code();

  /**
   * 获取对应的语义化 HTTP 状态码（例如 400、401、403、404、409、422、423、429、500、503）。
   *
   * @return HTTP 状态码
   */
  int httpStatus();

  /**
   * 获取默认中文错误提示信息。
   *
   * @return 默认错误提示
   */
  String defaultMessage();
}
