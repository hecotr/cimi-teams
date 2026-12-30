package com.cimi.teams.platform.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.function.Supplier;

/**
 * 基于 Micrometer {@link MeterRegistry} 的统一业务与系统指标封装。
 *
 * <p>提供计数器、耗时记录、Callable 耗时包装以及有界线程池观测指标绑定能力，遵循 {@code backend-java-imple.md §4.6}
 * 关于所有有界线程池暴露活跃线程数、队列长度与完成任务数并纳入告警的约束。
 */
public class TeamsMetrics {

  /** 线程池活跃线程数 Gauge 指标名。 */
  public static final String METRIC_THREAD_POOL_ACTIVE = "teams.threadpool.active";

  /** 线程池当前队列长度 Gauge 指标名。 */
  public static final String METRIC_THREAD_POOL_QUEUE_SIZE = "teams.threadpool.queue.size";

  /** 线程池累计完成任务数 Gauge 指标名。 */
  public static final String METRIC_THREAD_POOL_COMPLETED_TASKS =
      "teams.threadpool.completed.tasks";

  /** 线程池名称标签键。 */
  public static final String TAG_POOL = "pool";

  private static final int TAG_PAIR_MODULO = 2;

  private final MeterRegistry meterRegistry;

  /**
   * 构造统一指标封装器。
   *
   * @param meterRegistry Micrometer 指标注册表，不能为空
   */
  public TeamsMetrics(MeterRegistry meterRegistry) {
    this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
  }

  /**
   * 递增指定名称与标签的计数器。
   *
   * @param name 指标名称，不能为空白
   * @param tags 成对出现的标签键值（{@code key1, value1, ...}）
   */
  public void incrementCounter(String name, String... tags) {
    validateMetricName(name);
    validateTags(tags);
    Counter.builder(name).tags(tags).register(meterRegistry).increment();
  }

  /**
   * 记录指定名称与标签的耗时分布。
   *
   * @param name 指标名称，不能为空白
   * @param duration 耗时时长，不能为空且不能为负数
   * @param tags 成对出现的标签键值（{@code key1, value1, ...}）
   */
  public void recordTimer(String name, Duration duration, String... tags) {
    validateMetricName(name);
    Objects.requireNonNull(duration, "duration must not be null");
    if (duration.isNegative()) {
      throw new IllegalArgumentException("duration must not be negative");
    }
    validateTags(tags);
    Timer.builder(name).tags(tags).register(meterRegistry).record(duration);
  }

  /**
   * 执行目标逻辑并自动记录耗时（即使抛出异常也会在 {@code finally} 中记录耗时并原样抛出异常）。
   *
   * @param name 指标名称，不能为空白
   * @param supplier 待计时的业务逻辑，不能为空
   * @param tags 成对出现的标签键值（{@code key1, value1, ...}）
   * @param <T> 返回值类型
   * @return 业务逻辑返回值
   */
  public <T> T recordCallable(String name, Supplier<T> supplier, String... tags) {
    validateMetricName(name);
    Objects.requireNonNull(supplier, "supplier must not be null");
    validateTags(tags);
    Timer.Sample sample = Timer.start(meterRegistry);
    try {
      return supplier.get();
    } finally {
      sample.stop(Timer.builder(name).tags(tags).register(meterRegistry));
    }
  }

  /**
   * 绑定有界线程池核心观测指标（活跃线程数、队列长度、累计完成任务数）。
   *
   * @param poolName 线程池逻辑名称（作为 {@code pool} 标签值），不能为空白
   * @param executor 待观测的 {@link ThreadPoolExecutor}，不能为空
   */
  public void bindThreadPoolMetrics(String poolName, ThreadPoolExecutor executor) {
    if (poolName == null || poolName.isBlank()) {
      throw new IllegalArgumentException("poolName must not be blank");
    }
    Objects.requireNonNull(executor, "executor must not be null");

    Gauge.builder(METRIC_THREAD_POOL_ACTIVE, executor, ThreadPoolExecutor::getActiveCount)
        .description("Active thread count of the bounded thread pool")
        .tag(TAG_POOL, poolName)
        .register(meterRegistry);

    Gauge.builder(METRIC_THREAD_POOL_QUEUE_SIZE, executor, pool -> pool.getQueue().size())
        .description("Current queue size of the bounded thread pool")
        .tag(TAG_POOL, poolName)
        .register(meterRegistry);

    Gauge.builder(
            METRIC_THREAD_POOL_COMPLETED_TASKS, executor, ThreadPoolExecutor::getCompletedTaskCount)
        .description("Total completed task count of the bounded thread pool")
        .tag(TAG_POOL, poolName)
        .register(meterRegistry);
  }

  private void validateMetricName(String name) {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("metric name must not be blank");
    }
  }

  private void validateTags(String... tags) {
    if (tags != null && tags.length % TAG_PAIR_MODULO != 0) {
      throw new IllegalArgumentException("tags must be provided in key-value pairs");
    }
  }
}
