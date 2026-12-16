package com.cimi.teams.platform.core.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/** {@link RequestContext}、{@link RequestContextHolder} 与 {@link ContextAwareTaskDecorator} 单元测试。 */
class RequestContextAndDecoratorTest {

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
    MDC.clear();
  }

  @Test
  void actorIdentityShouldResolveByActorType() {
    RequestContext human =
        RequestContext.builder()
            .userId("u-100")
            .actorId("m-200")
            .actorType(ActorType.HUMAN)
            .build();
    assertThat(human.actorIdentity()).isEqualTo("u-100");

    RequestContext agent =
        RequestContext.builder()
            .userId("u-100")
            .actorId("agent-member-1")
            .actorType(ActorType.AGENT)
            .build();
    assertThat(agent.actorIdentity()).isEqualTo("agent-member-1");

    RequestContext system =
        RequestContext.builder()
            .actorType(ActorType.SYSTEM)
            .entrySource(EntrySource.SCHEDULER)
            .build();
    assertThat(system.actorIdentity()).isEqualTo(RequestContext.SYSTEM_ACTOR_IDENTITY);
  }

  @Test
  void holderShouldSynchronizeMdcAndRestoreOnNestedAndException() {
    assertThat(RequestContextHolder.get()).isEmpty();
    assertThatThrownBy(RequestContextHolder::require)
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4010);

    RequestContext outer =
        RequestContext.builder()
            .traceId("trace-outer")
            .userId("user-outer")
            .actorId("actor-outer")
            .actorType(ActorType.HUMAN)
            .entrySource(EntrySource.WEB)
            .build();
    RequestContext inner =
        RequestContext.builder()
            .traceId("trace-inner")
            .userId("user-inner")
            .actorId("actor-inner")
            .actorType(ActorType.AGENT)
            .entrySource(EntrySource.MCP)
            .build();

    RequestContextHolder.runWith(
        outer,
        () -> {
          assertThat(RequestContextHolder.require()).isEqualTo(outer);
          assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isEqualTo("trace-outer");
          assertThat(MDC.get(RequestContextHolder.MDC_USER_ID)).isEqualTo("user-outer");
          assertThat(MDC.get(RequestContextHolder.MDC_ACTOR_ID)).isEqualTo("actor-outer");

          assertThatThrownBy(
                  () ->
                      RequestContextHolder.runWith(
                          inner,
                          () -> {
                            assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID))
                                .isEqualTo("trace-inner");
                            throw new IllegalStateException("boom");
                          }))
              .isInstanceOf(IllegalStateException.class);

          assertThat(RequestContextHolder.require()).isEqualTo(outer);
          assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isEqualTo("trace-outer");
          assertThat(MDC.get(RequestContextHolder.MDC_ACTOR_ID)).isEqualTo("actor-outer");
        });

    assertThat(RequestContextHolder.get()).isEmpty();
    assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isNull();
    assertThat(MDC.get(RequestContextHolder.MDC_USER_ID)).isNull();
    assertThat(MDC.get(RequestContextHolder.MDC_ACTOR_ID)).isNull();
  }

  @Test
  void taskDecoratorShouldPropagateAndCleanupOnReusedWorkerThread() throws Exception {
    ContextAwareTaskDecorator decorator = new ContextAwareTaskDecorator();
    ThreadPoolExecutor singleThreadPool =
        new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(8));

    try {
      RequestContext parentCtx =
          RequestContext.builder()
              .traceId("trace-async-1")
              .userId("user-async-1")
              .actorId("actor-async-1")
              .actorType(ActorType.HUMAN)
              .projectId("proj-1")
              .teamId("team-1")
              .entrySource(EntrySource.WEB)
              .clientIp("127.0.0.1")
              .build();

      AtomicReference<RequestContext> capturedCtx = new AtomicReference<>();
      AtomicReference<String> capturedTrace = new AtomicReference<>();
      AtomicReference<String> capturedCustomMdc = new AtomicReference<>();

      Runnable decoratedTask =
          RequestContextHolder.callWith(
              parentCtx,
              () -> {
                MDC.put("customKey", "customVal");
                try {
                  return decorator.decorate(
                      () -> {
                        capturedCtx.set(RequestContextHolder.getOrNull());
                        capturedTrace.set(MDC.get(RequestContextHolder.MDC_TRACE_ID));
                        capturedCustomMdc.set(MDC.get("customKey"));
                      });
                } finally {
                  MDC.remove("customKey");
                }
              });

      Future<?> first = singleThreadPool.submit(decoratedTask);
      first.get(5, TimeUnit.SECONDS);

      assertThat(capturedCtx.get()).isEqualTo(parentCtx);
      assertThat(capturedTrace.get()).isEqualTo("trace-async-1");
      assertThat(capturedCustomMdc.get()).isEqualTo("customVal");

      // 在同一个复用线程上提交无上下文任务，验证不会串号
      AtomicReference<RequestContext> leakedCtx = new AtomicReference<>();
      AtomicReference<String> leakedMdc = new AtomicReference<>();
      Future<?> second =
          singleThreadPool.submit(
              () -> {
                leakedCtx.set(RequestContextHolder.getOrNull());
                leakedMdc.set(MDC.get(RequestContextHolder.MDC_TRACE_ID));
              });
      second.get(5, TimeUnit.SECONDS);

      assertThat(leakedCtx.get()).isNull();
      assertThat(leakedMdc.get()).isNull();
    } finally {
      singleThreadPool.shutdownNow();
    }
  }
}
