package com.cimi.teams.platform.web.config;

import com.cimi.teams.platform.core.context.ContextAwareTaskDecorator;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Java 17 有界线程池隔离配置（对齐 {@code backend-java-imple.md §4.6}）。
 *
 * <p>严格遵循阿里巴巴 Java 开发规范与并发隔离约束：禁止使用 {@code Executors.new*}，所有异步线程池显式配置核心/最大线程数、有界队列容量、拒绝策略、优雅停机以及
 * {@link ContextAwareTaskDecorator}，确保 {@code RequestContext} 与 MDC 跨线程安全传播且不拖垮 Tomcat 工作线程。
 */
@AutoConfiguration
public class TeamsThreadPoolConfig {

  /** IM 实时推送专用有界线程池 Bean 名称。 */
  public static final String IM_PUSH_EXECUTOR = "imPushExecutor";

  /** 外部依赖调用专用有界线程池 Bean 名称。 */
  public static final String EXTERNAL_CALL_EXECUTOR = "externalCallExecutor";

  /** 进程内异步事件处理专用有界线程池 Bean 名称。 */
  public static final String ASYNC_EVENT_EXECUTOR = "asyncEventExecutor";

  private static final int DEFAULT_KEEP_ALIVE_SECONDS = 60;
  private static final int DEFAULT_AWAIT_TERMINATION_SECONDS = 30;

  private static final int IM_PUSH_CORE_SIZE = 8;
  private static final int IM_PUSH_MAX_SIZE = 32;
  private static final int IM_PUSH_QUEUE_CAPACITY = 2000;

  private static final int EXTERNAL_CALL_CORE_SIZE = 8;
  private static final int EXTERNAL_CALL_MAX_SIZE = 32;
  private static final int EXTERNAL_CALL_QUEUE_CAPACITY = 200;

  private static final int ASYNC_EVENT_CORE_SIZE = 4;
  private static final int ASYNC_EVENT_MAX_SIZE = 16;
  private static final int ASYNC_EVENT_QUEUE_CAPACITY = 500;

  /**
   * IM 推送扇出有界线程池。慢客户端堆积时按 {@link ThreadPoolExecutor.AbortPolicy} 快速拒绝，避免反压阻塞其他会话连接。
   *
   * @return 有界 {@link ThreadPoolTaskExecutor}
   */
  @Bean(name = IM_PUSH_EXECUTOR)
  @ConditionalOnMissingBean(name = IM_PUSH_EXECUTOR)
  public ThreadPoolTaskExecutor imPushExecutor() {
    return buildBoundedExecutor(
        "teams-im-push-",
        IM_PUSH_CORE_SIZE,
        IM_PUSH_MAX_SIZE,
        IM_PUSH_QUEUE_CAPACITY,
        new ThreadPoolExecutor.AbortPolicy());
  }

  /**
   * 外部服务（AI 网关、文件服务、SSO 等）调用隔离有界线程池。
   *
   * @return 有界 {@link ThreadPoolTaskExecutor}
   */
  @Bean(name = EXTERNAL_CALL_EXECUTOR)
  @ConditionalOnMissingBean(name = EXTERNAL_CALL_EXECUTOR)
  public ThreadPoolTaskExecutor externalCallExecutor() {
    return buildBoundedExecutor(
        "teams-ext-call-",
        EXTERNAL_CALL_CORE_SIZE,
        EXTERNAL_CALL_MAX_SIZE,
        EXTERNAL_CALL_QUEUE_CAPACITY,
        new ThreadPoolExecutor.AbortPolicy());
  }

  /**
   * 进程内异步事件与轻量后台任务有界线程池。
   *
   * @return 有界 {@link ThreadPoolTaskExecutor}
   */
  @Bean(name = ASYNC_EVENT_EXECUTOR)
  @ConditionalOnMissingBean(name = ASYNC_EVENT_EXECUTOR)
  public ThreadPoolTaskExecutor asyncEventExecutor() {
    return buildBoundedExecutor(
        "teams-async-evt-",
        ASYNC_EVENT_CORE_SIZE,
        ASYNC_EVENT_MAX_SIZE,
        ASYNC_EVENT_QUEUE_CAPACITY,
        new ThreadPoolExecutor.CallerRunsPolicy());
  }

  private static ThreadPoolTaskExecutor buildBoundedExecutor(
      String threadNamePrefix,
      int corePoolSize,
      int maxPoolSize,
      int queueCapacity,
      RejectedExecutionHandler rejectedExecutionHandler) {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setThreadNamePrefix(threadNamePrefix);
    executor.setCorePoolSize(corePoolSize);
    executor.setMaxPoolSize(maxPoolSize);
    executor.setQueueCapacity(queueCapacity);
    executor.setKeepAliveSeconds(DEFAULT_KEEP_ALIVE_SECONDS);
    executor.setRejectedExecutionHandler(rejectedExecutionHandler);
    executor.setTaskDecorator(new ContextAwareTaskDecorator());
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(DEFAULT_AWAIT_TERMINATION_SECONDS);
    return executor;
  }
}
