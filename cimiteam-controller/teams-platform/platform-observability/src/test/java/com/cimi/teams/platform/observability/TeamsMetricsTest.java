package com.cimi.teams.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link TeamsMetrics} 单元测试。 */
class TeamsMetricsTest {

  private SimpleMeterRegistry meterRegistry;
  private TeamsMetrics teamsMetrics;

  @BeforeEach
  void setUp() {
    meterRegistry = new SimpleMeterRegistry();
    teamsMetrics = new TeamsMetrics(meterRegistry);
  }

  @Test
  void incrementCounterShouldRegisterAndIncrementWithTags() {
    teamsMetrics.incrementCounter("teams.message.sent", "channel", "im", "result", "ok");
    teamsMetrics.incrementCounter("teams.message.sent", "channel", "im", "result", "ok");

    Counter counter =
        meterRegistry.get("teams.message.sent").tags("channel", "im", "result", "ok").counter();
    assertThat(counter.count()).isEqualTo(2.0);
  }

  @Test
  void recordTimerShouldRecordDurationWithTags() {
    teamsMetrics.recordTimer("teams.router.latency", Duration.ofMillis(125), "path", "fast");

    Timer timer = meterRegistry.get("teams.router.latency").tags("path", "fast").timer();
    assertThat(timer.count()).isEqualTo(1L);
    assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(125.0);
  }

  @Test
  void recordCallableShouldReturnResultAndRecordTimer() {
    String value =
        teamsMetrics.recordCallable("teams.mailbox.claim", () -> "claimed", "result", "ok");

    assertThat(value).isEqualTo("claimed");
    Timer timer = meterRegistry.get("teams.mailbox.claim").tags("result", "ok").timer();
    assertThat(timer.count()).isEqualTo(1L);
  }

  @Test
  void recordCallableShouldRecordTimerEvenWhenSupplierThrows() {
    assertThatThrownBy(
            () ->
                teamsMetrics.recordCallable(
                    "teams.mailbox.claim",
                    () -> {
                      throw new IllegalStateException("claim failed");
                    },
                    "result",
                    "error"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("claim failed");

    Timer timer = meterRegistry.get("teams.mailbox.claim").tags("result", "error").timer();
    assertThat(timer.count()).isEqualTo(1L);
  }

  @Test
  void bindThreadPoolMetricsShouldExposeActiveQueueAndCompletedGauges()
      throws InterruptedException {
    AtomicInteger threadSeq = new AtomicInteger(1);
    ThreadPoolExecutor executor =
        new ThreadPoolExecutor(
            1,
            1,
            30L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4),
            r -> new Thread(r, "test-pool-" + threadSeq.getAndIncrement()),
            new ThreadPoolExecutor.AbortPolicy());

    try {
      teamsMetrics.bindThreadPoolMetrics("ws-push", executor);

      CountDownLatch taskStarted = new CountDownLatch(1);
      CountDownLatch releaseTask = new CountDownLatch(1);
      CountDownLatch queuedDone = new CountDownLatch(1);

      executor.execute(
          () -> {
            taskStarted.countDown();
            try {
              releaseTask.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
              Thread.currentThread().interrupt();
            }
          });
      assertThat(taskStarted.await(5, TimeUnit.SECONDS)).isTrue();

      executor.execute(queuedDone::countDown);

      Gauge activeGauge =
          meterRegistry.get(TeamsMetrics.METRIC_THREAD_POOL_ACTIVE).tag("pool", "ws-push").gauge();
      Gauge queueGauge =
          meterRegistry
              .get(TeamsMetrics.METRIC_THREAD_POOL_QUEUE_SIZE)
              .tag("pool", "ws-push")
              .gauge();
      Gauge completedGauge =
          meterRegistry
              .get(TeamsMetrics.METRIC_THREAD_POOL_COMPLETED_TASKS)
              .tag("pool", "ws-push")
              .gauge();

      assertThat(activeGauge.value()).isEqualTo(1.0);
      assertThat(queueGauge.value()).isEqualTo(1.0);

      releaseTask.countDown();
      assertThat(queuedDone.await(5, TimeUnit.SECONDS)).isTrue();

      executor.shutdown();
      assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
      assertThat(completedGauge.value()).isEqualTo(2.0);
      assertThat(queueGauge.value()).isEqualTo(0.0);
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void shouldRejectInvalidArguments() {
    assertThatThrownBy(() -> teamsMetrics.incrementCounter(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> teamsMetrics.incrementCounter("teams.metric", "orphanTag"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> teamsMetrics.recordTimer("teams.timer", Duration.ofMillis(-1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> teamsMetrics.bindThreadPoolMetrics(" ", null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
