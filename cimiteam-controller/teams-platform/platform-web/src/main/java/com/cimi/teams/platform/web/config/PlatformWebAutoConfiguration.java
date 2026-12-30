package com.cimi.teams.platform.web.config;

import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.platform.web.filter.RequestContextFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * {@code platform-web} 自动配置类。
 *
 * <p>注册全局异常处理器 {@link GlobalExceptionHandler} 与请求上下文过滤器 {@link RequestContextFilter}。
 */
@AutoConfiguration
public class PlatformWebAutoConfiguration {

  /**
   * 注册全局 REST 异常处理器。
   *
   * @return {@link GlobalExceptionHandler} 实例
   */
  @Bean
  @ConditionalOnMissingBean
  public GlobalExceptionHandler globalExceptionHandler() {
    return new GlobalExceptionHandler();
  }

  /**
   * 注册 HTTP 请求上下文过滤器。
   *
   * @return {@link RequestContextFilter} 实例
   */
  @Bean
  @ConditionalOnMissingBean
  public RequestContextFilter teamsRequestContextFilter() {
    return new RequestContextFilter();
  }
}
