package com.cimi.teams.platform.messaging.outbox;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * Outbox 异步事件中继投递器。
 *
 * <p>从 {@link OutboxService} 拉取待发送事件批次，使用 {@link KafkaTemplate} 按 {@code partitionKey} 投递至目标
 * Topic：发送成功标记 {@link OutboxStatus#SENT}；发送失败时按指数退避更新 {@code next_retry_at}，超过最大重试次数则标记为 {@link
 * OutboxStatus#DEAD}。
 *
 * <p>本类不硬编码 {@code @Scheduled}，由外部调度器（如 {@code platform-scheduler}）或调用方按需触发，以避免干扰测试环境。
 */
public class OutboxRelay {

  private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

  /** 默认单次中继拉取批次大小。 */
  public static final int DEFAULT_BATCH_SIZE = 100;

  /** 默认最大重试次数。 */
  public static final int DEFAULT_MAX_RETRIES = 5;

  /** 默认单条消息等待 Kafka Broker 确认的超时时间。 */
  public static final Duration DEFAULT_SEND_TIMEOUT = Duration.ofSeconds(10);

  private final OutboxService outboxService;
  private final KafkaTemplate<String, String> kafkaTemplate;
  private final int defaultBatchSize;
  private final int maxRetries;
  private final Duration sendTimeout;

  /**
   * 使用默认批次大小（{@value #DEFAULT_BATCH_SIZE}）、最大重试次数（{@value #DEFAULT_MAX_RETRIES}）与发送超时构造中继器。
   *
   * @param outboxService Outbox 持久化服务
   * @param kafkaTemplate Kafka 发送模板
   */
  public OutboxRelay(OutboxService outboxService, KafkaTemplate<String, String> kafkaTemplate) {
    this(
        outboxService,
        kafkaTemplate,
        DEFAULT_BATCH_SIZE,
        DEFAULT_MAX_RETRIES,
        DEFAULT_SEND_TIMEOUT);
  }

  /**
   * 使用自定义参数构造中继器。
   *
   * @param outboxService Outbox 持久化服务
   * @param kafkaTemplate Kafka 发送模板
   * @param defaultBatchSize 默认批次大小（必须大于 0）
   * @param maxRetries 最大重试次数（必须大于 0）
   * @param sendTimeout 单条消息发送等待超时（必须为正数）
   */
  public OutboxRelay(
      OutboxService outboxService,
      KafkaTemplate<String, String> kafkaTemplate,
      int defaultBatchSize,
      int maxRetries,
      Duration sendTimeout) {
    this.outboxService = Objects.requireNonNull(outboxService, "outboxService must not be null");
    this.kafkaTemplate = Objects.requireNonNull(kafkaTemplate, "kafkaTemplate must not be null");
    if (defaultBatchSize <= 0) {
      throw new IllegalArgumentException("defaultBatchSize must be positive");
    }
    if (maxRetries <= 0) {
      throw new IllegalArgumentException("maxRetries must be positive");
    }
    if (sendTimeout == null || sendTimeout.isZero() || sendTimeout.isNegative()) {
      throw new IllegalArgumentException("sendTimeout must be positive");
    }
    this.defaultBatchSize = defaultBatchSize;
    this.maxRetries = maxRetries;
    this.sendTimeout = sendTimeout;
  }

  /**
   * 使用默认批次大小执行一次 Outbox 中继投递。
   *
   * @return 本轮投递统计结果
   */
  public RelayResult relayBatch() {
    return relayBatch(defaultBatchSize);
  }

  /**
   * 拉取指定上限的待投递事件并逐条发送至 Kafka。
   *
   * @param batchSize 本次拉取上限
   * @return 本轮投递统计结果
   */
  public RelayResult relayBatch(int batchSize) {
    List<OutboxEventEntity> pendingEvents = outboxService.fetchPendingBatch(batchSize);
    if (pendingEvents.isEmpty()) {
      return RelayResult.empty();
    }

    int sentCount = 0;
    int retriedCount = 0;
    int deadCount = 0;

    for (OutboxEventEntity event : pendingEvents) {
      int currentAttempts = event.getAttempts() == null ? 0 : event.getAttempts();
      try {
        kafkaTemplate
            .send(event.getTopic(), event.getPartitionKey(), event.getPayload())
            .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
        outboxService.markSent(event.getId());
        sentCount++;
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        OutboxStatus nextStatus =
            outboxService.markRetryOrDead(
                event.getId(), currentAttempts, maxRetries, extractErrorMessage(ex));
        if (nextStatus == OutboxStatus.DEAD) {
          deadCount++;
        } else {
          retriedCount++;
        }
        log.warn("Outbox 中继线程被中断，提前结束当前批次: id={}", event.getId());
        break;
      } catch (ExecutionException | TimeoutException | RuntimeException ex) {
        String errorMessage = extractErrorMessage(ex);
        OutboxStatus nextStatus =
            outboxService.markRetryOrDead(event.getId(), currentAttempts, maxRetries, errorMessage);
        if (nextStatus == OutboxStatus.DEAD) {
          deadCount++;
        } else {
          retriedCount++;
        }
      }
    }

    return new RelayResult(pendingEvents.size(), sentCount, retriedCount, deadCount);
  }

  private static String extractErrorMessage(Throwable ex) {
    Throwable root =
        (ex instanceof ExecutionException && ex.getCause() != null) ? ex.getCause() : ex;
    String message = root.getMessage();
    if (message == null || message.isBlank()) {
      return root.getClass().getSimpleName();
    }
    return root.getClass().getSimpleName() + ": " + message;
  }

  /**
   * 单轮中继执行统计结果。
   *
   * @param fetchedCount 本轮拉取事件总数
   * @param sentCount 成功发送并标记 {@link OutboxStatus#SENT} 的数量
   * @param retriedCount 发送失败并安排退避重试的数量
   * @param deadCount 达到最大重试次数转入 {@link OutboxStatus#DEAD} 的数量
   */
  public record RelayResult(int fetchedCount, int sentCount, int retriedCount, int deadCount) {

    /**
     * 返回空批次统计结果。
     *
     * @return 全零结果
     */
    public static RelayResult empty() {
      return new RelayResult(0, 0, 0, 0);
    }
  }
}
