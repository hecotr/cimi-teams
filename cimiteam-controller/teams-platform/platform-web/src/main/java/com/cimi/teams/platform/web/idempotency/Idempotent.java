package com.cimi.teams.platform.web.idempotency;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 标记控制器写接口支持基于 {@code Idempotency-Key} 请求头的幂等控制（对齐 {@code phase1-api.md §0.4}）。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {

  /** 幂等键请求头默认名称。 */
  String DEFAULT_HEADER_NAME = "Idempotency-Key";

  /** 默认幂等记录保留秒数（24 小时）。 */
  long DEFAULT_TTL_SECONDS = 86_400L;

  /**
   * 读取幂等键的 HTTP 请求头名称。
   *
   * @return 请求头名称，默认 {@value #DEFAULT_HEADER_NAME}
   */
  String headerName() default DEFAULT_HEADER_NAME;

  /**
   * 是否强制要求调用方必须携带幂等键（例如 {@code POST /messages:toTask} 要求为 {@code true}）。
   *
   * @return {@code true} 表示缺失请求头时直接返回 400
   */
  boolean required() default false;

  /**
   * 幂等记录有效期（秒）。
   *
   * @return 有效秒数，默认 {@value #DEFAULT_TTL_SECONDS}（24 小时）
   */
  long ttlSeconds() default DEFAULT_TTL_SECONDS;
}
