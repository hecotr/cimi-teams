package com.cimi.teams.platform.messaging.envelope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class EventEnvelopeTest {

  private final ObjectMapper objectMapper = JsonMapper.builder().build();

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
  }

  @Test
  void shouldCreateEnvelopeWithDefaultsAndTraceCorrelationId() {
    String traceId = IdGenerator.nextId();
    String aggregateId = IdGenerator.nextId();
    RequestContext ctx =
        RequestContext.builder()
            .traceId(traceId)
            .actorId("user-1")
            .actorType(ActorType.HUMAN)
            .entrySource(EntrySource.WEB)
            .build();

    EventEnvelope<Map<String, Object>> envelope =
        RequestContextHolder.callWith(
            ctx,
            () ->
                EventEnvelope.of(
                    "mailbox.ready",
                    "MEMBER_SESSION",
                    aggregateId,
                    Map.of("readyCount", 2, "topPriority", 1)));

    assertThat(IdGenerator.isValidId(envelope.eventId())).isTrue();
    assertThat(envelope.eventType()).isEqualTo("mailbox.ready");
    assertThat(envelope.schemaVersion()).isEqualTo(EventEnvelope.DEFAULT_SCHEMA_VERSION);
    assertThat(envelope.occurredAt()).isNotNull();
    assertThat(envelope.occurredAt().getOffset()).isEqualTo(ZoneOffset.ofHours(8));
    assertThat(envelope.aggregateType()).isEqualTo("MEMBER_SESSION");
    assertThat(envelope.aggregateId()).isEqualTo(aggregateId);
    assertThat(envelope.causationId()).isNull();
    assertThat(envelope.correlationId()).isEqualTo(traceId);
    assertThat(envelope.data()).containsEntry("readyCount", 2);
  }

  @Test
  void shouldCreateEnvelopeWithExplicitCausationAndCorrelation() {
    String aggregateId = IdGenerator.nextId();
    String causationId = IdGenerator.nextId();
    String correlationId = IdGenerator.nextId();

    EventEnvelope<String> envelope =
        EventEnvelope.of(
            "message.created",
            "CONVERSATION",
            aggregateId,
            causationId,
            correlationId,
            "hello-world");

    assertThat(IdGenerator.isValidId(envelope.eventId())).isTrue();
    assertThat(envelope.schemaVersion()).isEqualTo("1.0");
    assertThat(envelope.causationId()).isEqualTo(causationId);
    assertThat(envelope.correlationId()).isEqualTo(correlationId);
    assertThat(envelope.data()).isEqualTo("hello-world");
  }

  @Test
  void shouldRejectInvalidFields() {
    String validId = IdGenerator.nextId();

    assertThatThrownBy(
            () ->
                new EventEnvelope<>(
                    "not-a-valid-hex-id",
                    "mailbox.ready",
                    "1.0",
                    OffsetDateTime.now(ZoneOffset.ofHours(8)),
                    "MEMBER_SESSION",
                    validId,
                    null,
                    null,
                    Map.of("k", "v")))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> EventEnvelope.of(" ", "MEMBER_SESSION", validId, Map.of("k", "v")))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> EventEnvelope.of("mailbox.ready", "", validId, Map.of("k", "v")))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> EventEnvelope.of("mailbox.ready", "MEMBER_SESSION", " ", Map.of()))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> EventEnvelope.of("mailbox.ready", "MEMBER_SESSION", validId, null))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void shouldSerializeEnvelopeToJsonWithExpectedFieldsAndOmitNullOptionals() {
    String aggregateId = IdGenerator.nextId();
    EventEnvelope<Map<String, Object>> envelope =
        EventEnvelope.of(
            "mailbox.ready",
            "MEMBER_SESSION",
            aggregateId,
            Map.of("memberSessionId", aggregateId, "readyCount", 1));

    String json = objectMapper.writeValueAsString(envelope);
    JsonNode root = objectMapper.readTree(json);

    assertThat(root.get("eventId").asString()).isEqualTo(envelope.eventId());
    assertThat(root.get("eventType").asString()).isEqualTo("mailbox.ready");
    assertThat(root.get("schemaVersion").asString()).isEqualTo("1.0");
    assertThat(root.get("occurredAt").asString()).isNotBlank();
    assertThat(root.get("aggregateType").asString()).isEqualTo("MEMBER_SESSION");
    assertThat(root.get("aggregateId").asString()).isEqualTo(aggregateId);
    assertThat(root.has("causationId")).isFalse();
    assertThat(root.has("correlationId")).isFalse();
    assertThat(root.get("data").get("readyCount").asInt()).isEqualTo(1);
  }
}
