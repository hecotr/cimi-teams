package com.cimi.teams.platform.web.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.platform.web.filter.RequestContextFilter;
import com.cimi.teams.platform.web.idempotency.Idempotent;
import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class TeamsThreadPoolConfigTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withConfiguration(
              AutoConfigurations.of(
                  PlatformWebAutoConfiguration.class, TeamsThreadPoolConfig.class));

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
  }

  @Test
  void registersBoundedIsolatedExecutorsWithContextPropagation() {
    contextRunner.run(
        context -> {
          assertThat(context).hasSingleBean(GlobalExceptionHandler.class);
          assertThat(context).hasSingleBean(RequestContextFilter.class);

          ThreadPoolTaskExecutor imPush =
              context.getBean(TeamsThreadPoolConfig.IM_PUSH_EXECUTOR, ThreadPoolTaskExecutor.class);
          ThreadPoolTaskExecutor externalCall =
              context.getBean(
                  TeamsThreadPoolConfig.EXTERNAL_CALL_EXECUTOR, ThreadPoolTaskExecutor.class);
          ThreadPoolTaskExecutor asyncEvent =
              context.getBean(
                  TeamsThreadPoolConfig.ASYNC_EVENT_EXECUTOR, ThreadPoolTaskExecutor.class);

          assertThat(imPush.getCorePoolSize()).isGreaterThan(0);
          assertThat(imPush.getMaxPoolSize()).isGreaterThanOrEqualTo(imPush.getCorePoolSize());
          assertThat(imPush.getQueueCapacity()).isBetween(1, 10_000);
          assertThat(imPush.getThreadNamePrefix()).isEqualTo("teams-im-push-");

          assertThat(externalCall.getCorePoolSize()).isGreaterThan(0);
          assertThat(externalCall.getQueueCapacity()).isBetween(1, 10_000);
          assertThat(externalCall.getThreadNamePrefix()).isEqualTo("teams-ext-call-");

          assertThat(asyncEvent.getCorePoolSize()).isGreaterThan(0);
          assertThat(asyncEvent.getQueueCapacity()).isBetween(1, 10_000);
          assertThat(asyncEvent.getThreadNamePrefix()).isEqualTo("teams-async-evt-");

          RequestContext parentContext =
              RequestContext.builder()
                  .traceId("trace-async-001")
                  .userId("user-88")
                  .actorId("user-88")
                  .actorType(ActorType.HUMAN)
                  .entrySource(EntrySource.WEB)
                  .build();

          CompletableFuture<String> workerTraceId = new CompletableFuture<>();
          RequestContextHolder.runWith(
              parentContext,
              () ->
                  asyncEvent.execute(
                      () -> {
                        RequestContext child = RequestContextHolder.getOrNull();
                        workerTraceId.complete(child == null ? null : child.traceId());
                      }));

          assertThat(workerTraceId.get(5, TimeUnit.SECONDS)).isEqualTo("trace-async-001");
        });
  }

  @Test
  void idempotentAnnotationHasExpectedDefaults() throws NoSuchMethodException {
    Method method = AnnotatedEndpoint.class.getDeclaredMethod("create");
    Idempotent annotation = method.getAnnotation(Idempotent.class);

    assertThat(annotation).isNotNull();
    assertThat(annotation.headerName()).isEqualTo("Idempotency-Key");
    assertThat(annotation.required()).isFalse();
    assertThat(annotation.ttlSeconds()).isEqualTo(86_400L);
  }

  private static final class AnnotatedEndpoint {
    @Idempotent
    @SuppressWarnings("unused")
    void create() {}
  }
}
