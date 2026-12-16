package com.cimi.teams.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/** {@link TraceContextPropagator} 单元测试。 */
class TraceContextPropagatorTest {

  private static final String VALID_TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
  private static final String VALID_TRACEPARENT = "00-" + VALID_TRACE_ID + "-00f067aa0ba902b7-01";

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
    MDC.clear();
  }

  @Test
  void extractTraceIdShouldPreferValidW3cTraceparentOverXTraceId() {
    Map<String, String> headers =
        Map.of("Traceparent", VALID_TRACEPARENT, "X-Trace-Id", "fallback-trace-id");

    Optional<String> extracted = TraceContextPropagator.extractTraceId(headers);

    assertThat(extracted).contains(VALID_TRACE_ID);
  }

  @Test
  void extractTraceIdShouldFallbackToXTraceIdWhenTraceparentMissingOrInvalid() {
    Map<String, String> headers =
        Map.of(
            "traceparent", "00-00000000000000000000000000000000-00f067aa0ba902b7-01",
            "x-trace-id", "custom-trace-123");

    Optional<String> extracted = TraceContextPropagator.extractTraceId(headers);

    assertThat(extracted).contains("custom-trace-123");
  }

  @Test
  void extractTraceIdShouldReturnEmptyWhenHeadersEmptyOrNull() {
    assertThat(TraceContextPropagator.extractTraceId(null)).isEmpty();
    assertThat(TraceContextPropagator.extractTraceId(Map.of())).isEmpty();
  }

  @Test
  void extractAndBindMdcShouldBindExtractedOrGeneratedTraceId() {
    String bound =
        TraceContextPropagator.extractAndBindMdc(Map.of("traceparent", VALID_TRACEPARENT));
    assertThat(bound).isEqualTo(VALID_TRACE_ID);
    assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isEqualTo(VALID_TRACE_ID);

    MDC.clear();
    String generated = TraceContextPropagator.extractAndBindMdc(Map.of());
    assertThat(IdGenerator.isValidId(generated)).isTrue();
    assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isEqualTo(generated);
  }

  @Test
  void injectShouldWriteBothTraceparentAndXTraceIdFromRequestContext() {
    RequestContext context = RequestContext.builder().traceId(VALID_TRACE_ID).build();
    Map<String, String> headers = new HashMap<>();

    RequestContextHolder.runWith(context, () -> TraceContextPropagator.inject(headers));

    assertThat(headers.get(TraceContextPropagator.HEADER_TRACE_ID)).isEqualTo(VALID_TRACE_ID);
    assertThat(headers.get(TraceContextPropagator.HEADER_TRACEPARENT))
        .matches("^00-" + VALID_TRACE_ID + "-[0-9a-f]{16}-01$");
  }

  @Test
  void injectShouldFallbackToMdcAndThenGenerateNewTraceId() {
    MDC.put(RequestContextHolder.MDC_TRACE_ID, VALID_TRACE_ID);
    Map<String, String> fromMdc = new HashMap<>();

    String injectedFromMdc = TraceContextPropagator.inject(fromMdc);
    assertThat(injectedFromMdc).isEqualTo(VALID_TRACE_ID);
    assertThat(fromMdc.get(TraceContextPropagator.HEADER_TRACE_ID)).isEqualTo(VALID_TRACE_ID);

    MDC.clear();
    Map<String, String> generatedHeaders = new HashMap<>();
    String generated = TraceContextPropagator.inject(generatedHeaders);
    assertThat(IdGenerator.isValidId(generated)).isTrue();
    assertThat(generatedHeaders.get(TraceContextPropagator.HEADER_TRACE_ID)).isEqualTo(generated);
    assertThat(generatedHeaders.get(TraceContextPropagator.HEADER_TRACEPARENT))
        .startsWith("00-" + generated + "-");
  }

  @Test
  void runWithExtractedTraceShouldRestorePreviousMdcEvenOnException() {
    MDC.put(RequestContextHolder.MDC_TRACE_ID, "outer-trace-id");

    TraceContextPropagator.runWithExtractedTrace(
        Map.of("traceparent", VALID_TRACEPARENT),
        () -> assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isEqualTo(VALID_TRACE_ID));

    assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isEqualTo("outer-trace-id");

    assertThatThrownBy(
            () ->
                TraceContextPropagator.runWithExtractedTrace(
                    Map.of("X-Trace-Id", "inner-trace"),
                    () -> {
                      assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID))
                          .isEqualTo("inner-trace");
                      throw new IllegalStateException("fail");
                    }))
        .isInstanceOf(IllegalStateException.class);

    assertThat(MDC.get(RequestContextHolder.MDC_TRACE_ID)).isEqualTo("outer-trace-id");
  }
}
