package com.cimi.teams.platform.expression;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import dev.cel.common.types.SimpleType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** {@link CelExpressionEvaluator} 与 {@link CelSandboxOptions} 单元测试。 */
class CelExpressionEvaluatorTest {

  private CelExpressionEvaluator createDefaultEvaluator() {
    CelSandboxOptions options =
        CelSandboxOptions.builder()
            .allowVariable("role", SimpleType.STRING)
            .allowVariable("priority", SimpleType.INT)
            .allowVariable("enabled", SimpleType.BOOL)
            .build();
    return new CelExpressionEvaluator(options);
  }

  @Test
  void evaluateBooleanShouldEvaluateValidConditions() {
    CelExpressionEvaluator evaluator = createDefaultEvaluator();
    String expr = "role == 'OWNER' && priority >= 3 && enabled";

    assertThat(
            evaluator.evaluateBoolean(
                expr, Map.of("role", "OWNER", "priority", 5L, "enabled", true)))
        .isTrue();
    assertThat(
            evaluator.evaluateBoolean(
                expr, Map.of("role", "MEMBER", "priority", 5L, "enabled", true)))
        .isFalse();
  }

  @Test
  void evaluateShouldSupportNonBooleanReturnTypes() {
    CelExpressionEvaluator evaluator = createDefaultEvaluator();

    Object result = evaluator.evaluate("priority * 10", Map.of("priority", 4L));
    assertThat(result).isEqualTo(40L);
  }

  @Test
  void evaluateBooleanShouldThrowWhenResultIsNotBoolean() {
    CelExpressionEvaluator evaluator = createDefaultEvaluator();

    assertThatThrownBy(() -> evaluator.evaluateBoolean("priority + 1", Map.of("priority", 1L)))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4221);
  }

  @Test
  void shouldRejectBlankOrOverlongExpression() {
    CelSandboxOptions options =
        CelSandboxOptions.builder()
            .maxExpressionLength(16)
            .allowVariable("enabled", SimpleType.BOOL)
            .build();
    CelExpressionEvaluator evaluator = new CelExpressionEvaluator(options);

    assertThatThrownBy(() -> evaluator.evaluateBoolean(null, Map.of()))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> evaluator.evaluateBoolean("   ", Map.of()))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(
            () -> evaluator.evaluateBoolean("enabled == true && enabled == true", Map.of()))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void shouldRejectUnallowedVariablesAndInvalidSyntax() {
    CelExpressionEvaluator evaluator = createDefaultEvaluator();

    // 运行时传入未在白名单中的变量
    assertThatThrownBy(
            () ->
                evaluator.evaluateBoolean(
                    "enabled == true", Map.of("enabled", true, "injected", "hack")))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    // 表达式中引用未声明变量
    assertThatThrownBy(() -> evaluator.evaluateBoolean("secret == 'abc'", Map.of()))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4221);

    // 非法语法
    assertThatThrownBy(() -> evaluator.evaluateBoolean("role ===", Map.of("role", "OWNER")))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4221);
  }

  @Test
  void compilationCacheShouldRemainBounded() {
    CelSandboxOptions options =
        CelSandboxOptions.builder()
            .maxCacheSize(4)
            .allowVariable("priority", SimpleType.INT)
            .build();
    CelExpressionEvaluator evaluator = new CelExpressionEvaluator(options);

    for (int i = 0; i < 10; i++) {
      boolean result = evaluator.evaluateBoolean("priority == " + i, Map.of("priority", (long) i));
      assertThat(result).isTrue();
    }
    assertThat(evaluator.cacheSize()).isLessThanOrEqualTo(4);
  }

  @Test
  void evaluatorShouldBeThreadSafeUnderConcurrentCalls() throws Exception {
    CelExpressionEvaluator evaluator = createDefaultEvaluator();
    int workers = 4;
    int totalTasks = 32;
    ThreadPoolExecutor pool =
        new ThreadPoolExecutor(
            workers, workers, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(totalTasks));
    try {
      List<Callable<Boolean>> tasks = new ArrayList<>();
      for (int i = 0; i < totalTasks; i++) {
        long p = i;
        tasks.add(
            () ->
                evaluator.evaluateBoolean(
                    "priority >= 0 && enabled", Map.of("priority", p, "enabled", true)));
      }
      List<Future<Boolean>> futures = pool.invokeAll(tasks);
      for (Future<Boolean> future : futures) {
        assertThat(future.get(5, TimeUnit.SECONDS)).isTrue();
      }
    } finally {
      pool.shutdownNow();
    }
  }
}
