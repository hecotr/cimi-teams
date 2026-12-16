package com.cimi.teams.platform.core.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** {@link DomainEvent} 契约测试。 */
class DomainEventTest {

  private record SampleDomainEvent(
      String eventId, String eventType, Instant occurredAt, String aggregateId)
      implements DomainEvent {}

  @Test
  void domainEventShouldExposeRequiredMetadata() {
    String eventId = IdGenerator.nextId();
    Instant now = Instant.now();
    DomainEvent event = new SampleDomainEvent(eventId, "task.created", now, "task-001");

    assertThat(event.eventId()).isEqualTo(eventId);
    assertThat(event.eventType()).isEqualTo("task.created");
    assertThat(event.occurredAt()).isEqualTo(now);
    assertThat(event.aggregateId()).isEqualTo("task-001");
  }
}
