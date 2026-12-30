package com.cimi.teams.event.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.event.api.EventRecordDto;
import com.cimi.teams.event.api.RecordEventCommand;
import com.cimi.teams.event.infrastructure.EventStoreEntity;
import com.cimi.teams.event.infrastructure.EventStoreMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link EventStoreApplicationService} 单元测试。 */
class EventStoreApplicationServiceTest {

  private EventStoreMapper eventStoreMapper;
  private EventStoreApplicationService service;

  @BeforeEach
  void setUp() {
    eventStoreMapper = mock(EventStoreMapper.class);
    service = new EventStoreApplicationService(eventStoreMapper);
  }

  @Test
  void recordEventPersistsEntityWithNormalizedDefaults() {
    when(eventStoreMapper.insert(any(EventStoreEntity.class))).thenReturn(1);

    RecordEventCommand command =
        new RecordEventCommand(
            "task.status_changed",
            null,
            "TASK",
            "task-1",
            3,
            "team-1",
            "sess-1",
            "task-1",
            "u1",
            "USER",
            null,
            "cause-1",
            "corr-1",
            "trace-1");

    EventRecordDto dto = service.recordEvent(command);

    assertThat(dto.id()).isNotBlank();
    assertThat(dto.type()).isEqualTo("task.status_changed");
    assertThat(dto.schemaVersion()).isEqualTo(1);
    assertThat(dto.payload()).isEqualTo("{}");
    assertThat(dto.teamId()).isEqualTo("team-1");

    ArgumentCaptor<EventStoreEntity> captor = ArgumentCaptor.forClass(EventStoreEntity.class);
    verify(eventStoreMapper).insert(captor.capture());
    assertThat(captor.getValue().getAggregateId()).isEqualTo("task-1");
    assertThat(captor.getValue().getPayload()).isEqualTo("{}");
  }

  @Test
  void listEventsReturnsMappedDtos() {
    EventStoreEntity entity = new EventStoreEntity();
    entity.setId("ev-1");
    entity.setType("message.created");
    entity.setSchemaVersion(1);
    entity.setAggregateType("MESSAGE");
    entity.setAggregateId("msg-1");
    entity.setTeamId("team-1");
    entity.setPayload("{\"seq\":1}");
    entity.setCreateTime(LocalDateTime.of(2026, 12, 12, 12, 30, 0));
    when(eventStoreMapper.selectList(any())).thenReturn(List.of(entity));

    List<EventRecordDto> result = service.listEvents("team-1", "message.created", 20);
    assertThat(result).hasSize(1);
    assertThat(result.get(0).id()).isEqualTo("ev-1");
    assertThat(result.get(0).type()).isEqualTo("message.created");
  }

  @Test
  void recordEventRejectsNullCommand() {
    assertThatThrownBy(() -> service.recordEvent(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
