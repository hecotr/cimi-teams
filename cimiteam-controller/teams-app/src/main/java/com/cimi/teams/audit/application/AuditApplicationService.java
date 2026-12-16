package com.cimi.teams.audit.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.AuditLogDto;
import com.cimi.teams.audit.api.AuditQuery;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.audit.domain.AuditActorType;
import com.cimi.teams.audit.domain.AuditPolicy;
import com.cimi.teams.audit.domain.AuditResult;
import com.cimi.teams.audit.domain.AuditSource;
import com.cimi.teams.audit.infrastructure.AuditLogEntity;
import com.cimi.teams.audit.infrastructure.AuditLogMapper;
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
 * 审计日志应用服务（实现 {@link AuditFacade}，覆盖 AD-009）。
 *
 * <p>提供只追加的审计日志落库与多维条件倒序检索能力。
 */
@Service
public class AuditApplicationService implements AuditFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String SQL_LIMIT_PREFIX = "LIMIT ";

  private final AuditLogMapper auditLogMapper;

  /**
   * 构造审计日志应用服务。
   *
   * @param auditLogMapper 审计日志 Mapper
   */
  public AuditApplicationService(AuditLogMapper auditLogMapper) {
    this.auditLogMapper = Objects.requireNonNull(auditLogMapper);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public AuditLogDto record(RecordAuditCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "记录审计日志请求不能为空");
    }
    String actorId =
        AuditPolicy.validateOptionalText(command.actorId(), "操作人 ID", AuditPolicy.MAX_ID_LENGTH);
    AuditActorType actorType = AuditActorType.parse(command.actorType());
    String actorName =
        AuditPolicy.validateOptionalText(command.actorName(), "操作人展示名", AuditPolicy.MAX_ID_LENGTH);
    String action = AuditPolicy.validateAction(command.action());
    String resourceType = AuditPolicy.validateResourceType(command.resourceType());
    String resourceId =
        AuditPolicy.validateOptionalText(command.resourceId(), "资源 ID", AuditPolicy.MAX_ID_LENGTH);
    String teamId =
        AuditPolicy.validateOptionalText(command.teamId(), "团队 ID", AuditPolicy.MAX_ID_LENGTH);
    String summary =
        AuditPolicy.validateOptionalText(command.summary(), "变更摘要", AuditPolicy.MAX_SUMMARY_LENGTH);
    String clientIp =
        AuditPolicy.validateOptionalText(command.clientIp(), "客户端 IP", AuditPolicy.MAX_ID_LENGTH);
    AuditSource source = AuditSource.parse(command.source());
    String traceId =
        AuditPolicy.validateOptionalText(command.traceId(), "Trace ID", AuditPolicy.MAX_ID_LENGTH);
    AuditResult result = AuditResult.parse(command.result());

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    AuditLogEntity entity = new AuditLogEntity();
    entity.setId(IdGenerator.nextId());
    entity.setActorId(actorId);
    entity.setActorType(actorType.name());
    entity.setActorName(actorName);
    entity.setAction(action);
    entity.setResourceType(resourceType);
    entity.setResourceId(resourceId);
    entity.setTeamId(teamId);
    entity.setSummary(summary);
    entity.setClientIp(clientIp);
    entity.setSource(source.name());
    entity.setTraceId(traceId);
    entity.setResult(result.name());
    entity.setCreateTime(now);
    entity.setUpdateTime(now);

    auditLogMapper.insert(entity);
    return toDto(entity);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public List<AuditLogDto> listAuditLogs(AuditQuery query) {
    AuditQuery effective =
        query == null
            ? new AuditQuery(null, null, null, null, null, null, null, null, null)
            : query;
    AuditPolicy.validateTimeRange(effective.fromTime(), effective.toTime());

    String actorId =
        AuditPolicy.validateOptionalText(effective.actorId(), "操作人 ID", AuditPolicy.MAX_ID_LENGTH);
    String resourceType =
        AuditPolicy.validateOptionalText(
            effective.resourceType(), "资源类型", AuditPolicy.MAX_RESOURCE_TYPE_LENGTH);
    String resourceId =
        AuditPolicy.validateOptionalText(
            effective.resourceId(), "资源 ID", AuditPolicy.MAX_ID_LENGTH);
    String action =
        AuditPolicy.validateOptionalText(effective.action(), "动作编码", AuditPolicy.MAX_ID_LENGTH);
    String teamId =
        AuditPolicy.validateOptionalText(effective.teamId(), "团队 ID", AuditPolicy.MAX_ID_LENGTH);
    String parsedResult =
        (effective.result() == null || effective.result().isBlank())
            ? null
            : AuditResult.parse(effective.result()).name();
    int limit = AuditPolicy.normalizeLimit(effective.limit());

    LambdaQueryWrapper<AuditLogEntity> wrapper =
        new LambdaQueryWrapper<AuditLogEntity>()
            .eq(actorId != null, AuditLogEntity::getActorId, actorId)
            .eq(resourceType != null, AuditLogEntity::getResourceType, resourceType)
            .eq(resourceId != null, AuditLogEntity::getResourceId, resourceId)
            .eq(action != null, AuditLogEntity::getAction, action)
            .eq(teamId != null, AuditLogEntity::getTeamId, teamId)
            .eq(parsedResult != null, AuditLogEntity::getResult, parsedResult)
            .ge(effective.fromTime() != null, AuditLogEntity::getCreateTime, effective.fromTime())
            .le(effective.toTime() != null, AuditLogEntity::getCreateTime, effective.toTime())
            .orderByDesc(AuditLogEntity::getCreateTime)
            .orderByDesc(AuditLogEntity::getId)
            .last(SQL_LIMIT_PREFIX + limit);

    List<AuditLogEntity> rows = auditLogMapper.selectList(wrapper);
    if (rows == null || rows.isEmpty()) {
      return List.of();
    }
    return rows.stream().map(this::toDto).toList();
  }

  private AuditLogDto toDto(AuditLogEntity entity) {
    return new AuditLogDto(
        entity.getId(),
        entity.getActorId(),
        entity.getActorType(),
        entity.getActorName(),
        entity.getAction(),
        entity.getResourceType(),
        entity.getResourceId(),
        entity.getTeamId(),
        entity.getSummary(),
        entity.getClientIp(),
        entity.getSource(),
        entity.getTraceId(),
        entity.getResult(),
        entity.getCreateTime());
  }
}
