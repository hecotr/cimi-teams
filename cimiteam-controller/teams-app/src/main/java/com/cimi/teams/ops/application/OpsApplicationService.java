package com.cimi.teams.ops.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.ops.api.DeadLetterDto;
import com.cimi.teams.ops.api.OpsFacade;
import com.cimi.teams.ops.api.OpsHealthSummaryDto;
import com.cimi.teams.ops.api.RecordDeadLetterCommand;
import com.cimi.teams.ops.domain.DeadLetterPolicy;
import com.cimi.teams.ops.domain.DeadLetterStatus;
import com.cimi.teams.ops.infrastructure.DeadLetterEntity;
import com.cimi.teams.ops.infrastructure.DeadLetterMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 运维与可观测应用服务（实现 {@link OpsFacade}，OPS-005 / OPS-006 / OPS-011 / OPS-012）。
 *
 * <p>负责死信记录幂等落库、条件查询、人工标记解决以及健康摘要聚合。
 */
@Service
public class OpsApplicationService implements OpsFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");

  private final DeadLetterMapper deadLetterMapper;
  private final KafkaTemplate<String, String> kafka;
  private final AuditFacade audit;

  /**
   * 构造运维应用服务。
   *
   * @param deadLetterMapper 死信表 Mapper
   */
  public OpsApplicationService(
      DeadLetterMapper deadLetterMapper, KafkaTemplate<String, String> kafka, AuditFacade audit) {
    this.kafka = kafka;
    this.audit = audit;
    this.deadLetterMapper = Objects.requireNonNull(deadLetterMapper);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public DeadLetterDto recordDeadLetter(RecordDeadLetterCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "死信记录请求不能为空");
    }
    String consumer =
        DeadLetterPolicy.validateRequiredText(
            command.consumer(), "消费者名称", DeadLetterPolicy.MAX_CONSUMER_LENGTH);
    String topic =
        DeadLetterPolicy.validateRequiredText(
            command.topic(), "Topic", DeadLetterPolicy.MAX_TOPIC_LENGTH);
    DeadLetterPolicy.validateCoordinates(command.partitionNo(), command.offsetNo());
    int attempts = DeadLetterPolicy.normalizeAttempts(command.attempts());
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);

    LambdaQueryWrapper<DeadLetterEntity> dedupQuery =
        new LambdaQueryWrapper<DeadLetterEntity>()
            .eq(DeadLetterEntity::getTopic, topic)
            .eq(DeadLetterEntity::getPartitionNo, command.partitionNo())
            .eq(DeadLetterEntity::getOffsetNo, command.offsetNo())
            .last("for update");
    DeadLetterEntity existing = deadLetterMapper.selectOne(dedupQuery);
    if (existing != null) {
      int currentAttempts = existing.getAttempts() != null ? existing.getAttempts() : 0;
      existing.setAttempts(Math.max(currentAttempts + 1, attempts));
      if (command.errorMessage() != null && !command.errorMessage().isBlank()) {
        existing.setErrorMessage(command.errorMessage());
      }
      existing.setUpdateBy(DeadLetterPolicy.DEFAULT_OPERATOR);
      existing.setUpdateTime(now);
      deadLetterMapper.updateById(existing);
      return toDto(existing);
    }

    DeadLetterEntity entity = new DeadLetterEntity();
    entity.setId(IdGenerator.nextId());
    entity.setConsumer(consumer);
    entity.setTopic(topic);
    entity.setPartitionNo(command.partitionNo());
    entity.setOffsetNo(command.offsetNo());
    entity.setMessageKey(command.messageKey());
    entity.setEventId(command.eventId());
    entity.setPayload(command.payload());
    entity.setErrorMessage(command.errorMessage());
    entity.setAttempts(attempts);
    entity.setStatus(DeadLetterStatus.NEW.name());
    entity.setCreateBy(DeadLetterPolicy.DEFAULT_OPERATOR);
    entity.setUpdateBy(DeadLetterPolicy.DEFAULT_OPERATOR);
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    deadLetterMapper.insert(entity);
    return toDto(entity);
  }

  @Override
  public List<DeadLetterDto> listDeadLetters(String status, String topic, Integer limit) {
    int effectiveLimit = DeadLetterPolicy.normalizeLimit(limit);
    LambdaQueryWrapper<DeadLetterEntity> query = new LambdaQueryWrapper<>();
    if (status != null && !status.isBlank()) {
      DeadLetterStatus parsed = DeadLetterStatus.parse(status);
      query.eq(DeadLetterEntity::getStatus, parsed.name());
    }
    if (topic != null && !topic.isBlank()) {
      query.eq(DeadLetterEntity::getTopic, topic.trim());
    }
    query.orderByDesc(DeadLetterEntity::getCreateTime);
    query.last("LIMIT " + effectiveLimit);
    return deadLetterMapper.selectList(query).stream().map(OpsApplicationService::toDto).toList();
  }

  @Override
  @Transactional(noRollbackFor = BizException.class)
  public DeadLetterDto markDeadLetterResolved(
      String deadLetterId, String resolutionStatus, String operatorId) {
    if (deadLetterId == null || deadLetterId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "死信 ID 不能为空");
    }
    DeadLetterStatus targetStatus = DeadLetterStatus.parseResolution(resolutionStatus);
    String operator = DeadLetterPolicy.normalizeOperator(operatorId);

    DeadLetterEntity entity = deadLetterMapper.lock(deadLetterId.trim());
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "死信记录不存在: " + deadLetterId);
    }

    DeadLetterStatus currentStatus = DeadLetterStatus.parse(entity.getStatus());
    if (currentStatus == targetStatus) {
      return toDto(entity);
    }
    if (currentStatus.isTerminal()) {
      throw new BizException(CommonErrorCode.COMMON_4091, "死信记录已处于终态: " + currentStatus.name());
    }

    if (targetStatus == DeadLetterStatus.REPLAYED) {
      if (entity.getPayload() == null || entity.getPayload().isBlank()) {
        recordAction(entity, operator, targetStatus, "FAILED");
        throw new BizException(CommonErrorCode.COMMON_4091, "死信缺少可重放的载荷");
      }
      try {
        kafka
            .send(
                entity.getTopic(),
                entity.getPartitionNo(),
                entity.getMessageKey(),
                entity.getPayload())
            .get(10, java.util.concurrent.TimeUnit.SECONDS);
      } catch (Exception failure) {
        if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
        recordAction(entity, operator, targetStatus, "FAILED");
        throw new BizException(CommonErrorCode.COMMON_5030, "Kafka 未确认重放，重试前请核对原事件");
      }
    }
    recordAction(entity, operator, targetStatus, "SUCCESS");
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    entity.setStatus(targetStatus.name());
    entity.setHandledBy(operator);
    entity.setHandledAt(now);
    entity.setUpdateBy(operator);
    entity.setUpdateTime(now);
    deadLetterMapper.updateById(entity);
    return toDto(entity);
  }

  private void recordAction(
      DeadLetterEntity entity, String actor, DeadLetterStatus action, String result) {
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "deadLetter." + action.name(),
            "DEAD_LETTER",
            entity.getId(),
            null,
            "topic="
                + entity.getTopic()
                + ", partition="
                + entity.getPartitionNo()
                + ", offset="
                + entity.getOffsetNo(),
            null,
            "WEB",
            null,
            result));
  }

  @Override
  public OpsHealthSummaryDto getHealthSummary() {
    long newCount = countByStatus(DeadLetterStatus.NEW);
    long resolvedCount =
        countByStatus(DeadLetterStatus.RESOLVED) + countByStatus(DeadLetterStatus.REPLAYED);
    long ignoredCount = countByStatus(DeadLetterStatus.IGNORED);
    long totalCount = newCount + resolvedCount + ignoredCount;
    String status = DeadLetterPolicy.evaluateHealthStatus(newCount);
    return new OpsHealthSummaryDto(
        status, newCount, resolvedCount, ignoredCount, totalCount, LocalDateTime.now(BEIJING_ZONE));
  }

  private long countByStatus(DeadLetterStatus status) {
    Long count =
        deadLetterMapper.selectCount(
            new LambdaQueryWrapper<DeadLetterEntity>()
                .eq(DeadLetterEntity::getStatus, status.name()));
    return count != null ? count : 0L;
  }

  private static DeadLetterDto toDto(DeadLetterEntity entity) {
    return new DeadLetterDto(
        entity.getId(),
        entity.getConsumer(),
        entity.getTopic(),
        entity.getPartitionNo() != null ? entity.getPartitionNo() : 0,
        entity.getOffsetNo() != null ? entity.getOffsetNo() : 0L,
        entity.getMessageKey(),
        entity.getEventId(),
        entity.getPayload(),
        entity.getErrorMessage(),
        entity.getAttempts() != null ? entity.getAttempts() : 0,
        entity.getStatus(),
        entity.getHandledBy(),
        entity.getHandledAt(),
        entity.getCreateTime(),
        entity.getUpdateTime());
  }
}
