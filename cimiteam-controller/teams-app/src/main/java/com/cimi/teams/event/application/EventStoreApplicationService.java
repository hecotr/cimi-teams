package com.cimi.teams.event.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.event.api.EventRecordDto;
import com.cimi.teams.event.api.EventStoreFacade;
import com.cimi.teams.event.api.RecordEventCommand;
import com.cimi.teams.event.domain.EventStorePolicy;
import com.cimi.teams.event.infrastructure.EventStoreEntity;
import com.cimi.teams.event.infrastructure.EventStoreMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 领域事件存储应用服务（实现 {@link EventStoreFacade}，覆盖 EV-002）。
 *
 * <p>提供领域事件只追加持久化写入与按团队及事件类型倒序检索能力。
 */
@Service
public class EventStoreApplicationService implements EventStoreFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String SQL_LIMIT_PREFIX = "LIMIT ";

  private final EventStoreMapper eventStoreMapper;

  /**
   * 构造领域事件存储应用服务。
   *
   * @param eventStoreMapper 领域事件存储 Mapper
   */
  public EventStoreApplicationService(EventStoreMapper eventStoreMapper) {
    this.eventStoreMapper = Objects.requireNonNull(eventStoreMapper);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public EventRecordDto recordEvent(RecordEventCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "记录领域事件请求不能为空");
    }
    String type = EventStorePolicy.validateType(command.type());
    int schemaVersion = EventStorePolicy.normalizeSchemaVersion(command.schemaVersion());
    String aggregateType = EventStorePolicy.validateAggregateType(command.aggregateType());
    String aggregateId = EventStorePolicy.validateAggregateId(command.aggregateId());
    String teamId =
        EventStorePolicy.validateOptionalText(
            command.teamId(), "团队 ID", EventStorePolicy.MAX_ID_LENGTH);
    String teamSessionId =
        EventStorePolicy.validateOptionalText(
            command.teamSessionId(), "协作会话 ID", EventStorePolicy.MAX_ID_LENGTH);
    String taskId =
        EventStorePolicy.validateOptionalText(
            command.taskId(), "任务 ID", EventStorePolicy.MAX_ID_LENGTH);
    String actorId =
        EventStorePolicy.validateOptionalText(
            command.actorId(), "操作者 ID", EventStorePolicy.MAX_ID_LENGTH);
    String actorType =
        EventStorePolicy.validateOptionalText(
            command.actorType(), "操作者类型", EventStorePolicy.MAX_ACTOR_TYPE_LENGTH);
    String payload = EventStorePolicy.normalizePayload(command.payload());
    String causationId =
        EventStorePolicy.validateOptionalText(
            command.causationId(), "因果事件 ID", EventStorePolicy.MAX_ID_LENGTH);
    String correlationId =
        EventStorePolicy.validateOptionalText(
            command.correlationId(), "关联链路 ID", EventStorePolicy.MAX_ID_LENGTH);
    String traceId =
        EventStorePolicy.validateOptionalText(
            command.traceId(), "Trace ID", EventStorePolicy.MAX_ID_LENGTH);

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    EventStoreEntity entity = new EventStoreEntity();
    entity.setId(IdGenerator.nextId());
    entity.setType(type);
    entity.setSchemaVersion(schemaVersion);
    entity.setAggregateType(aggregateType);
    entity.setAggregateId(aggregateId);
    entity.setAggregateVersion(command.aggregateVersion());
    entity.setTeamId(teamId);
    entity.setTeamSessionId(teamSessionId);
    entity.setTaskId(taskId);
    entity.setActorId(actorId);
    entity.setActorType(actorType);
    entity.setPayload(payload);
    entity.setCausationId(causationId);
    entity.setCorrelationId(correlationId);
    entity.setTraceId(traceId);
    entity.setCreateTime(now);
    entity.setUpdateTime(now);

    eventStoreMapper.insert(entity);
    return toDto(entity);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public List<EventRecordDto> listEvents(String teamId, String eventType, int limit) {
    String validTeamId = EventStorePolicy.validateTeamId(teamId);
    String validEventType =
        EventStorePolicy.validateOptionalText(eventType, "事件类型", EventStorePolicy.MAX_TYPE_LENGTH);
    int normalizedLimit = EventStorePolicy.normalizeLimit(limit);

    LambdaQueryWrapper<EventStoreEntity> wrapper =
        new LambdaQueryWrapper<EventStoreEntity>()
            .eq(EventStoreEntity::getTeamId, validTeamId)
            .eq(validEventType != null, EventStoreEntity::getType, validEventType)
            .orderByDesc(EventStoreEntity::getCreateTime)
            .orderByDesc(EventStoreEntity::getId)
            .last(SQL_LIMIT_PREFIX + normalizedLimit);

    List<EventStoreEntity> entities = eventStoreMapper.selectList(wrapper);
    if (entities == null || entities.isEmpty()) {
      return List.of();
    }
    return entities.stream().map(this::toDto).toList();
  }

  private EventRecordDto toDto(EventStoreEntity entity) {
    return new EventRecordDto(
        entity.getId(),
        entity.getType(),
        entity.getSchemaVersion() == null
            ? EventStorePolicy.DEFAULT_SCHEMA_VERSION
            : entity.getSchemaVersion(),
        entity.getAggregateType(),
        entity.getAggregateId(),
        entity.getAggregateVersion(),
        entity.getTeamId(),
        entity.getTeamSessionId(),
        entity.getTaskId(),
        entity.getActorId(),
        entity.getActorType(),
        entity.getPayload(),
        entity.getCausationId(),
        entity.getCorrelationId(),
        entity.getTraceId(),
        entity.getCreateTime());
  }
}
