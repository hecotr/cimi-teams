package com.cimi.teams.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class StageHookRunnerTest {
  @Test
  void timeoutBlocksAndAllowsRetry() throws Exception {
    try (var runner = new StageHookRunner(200)) {
      assertThatThrownBy(
              () ->
                  runner.run(
                      () -> {
                        new CountDownLatch(1).await();
                        return true;
                      }))
          .isInstanceOf(TimeoutException.class);
      assertThat(runner.run(() -> true)).isTrue();
    }
  }
}
