package com.cimi.teams.context.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.context.api.AddContextItemCommand;
import com.cimi.teams.context.api.ContextFacade;
import com.cimi.teams.context.api.ContextItemDto;
import com.cimi.teams.context.api.ContextSummaryDto;
import com.cimi.teams.context.api.ConversationContextDto;
import com.cimi.teams.context.api.UpsertContextSummaryCommand;
import com.cimi.teams.context.domain.ContextItemType;
import com.cimi.teams.context.domain.ContextPolicy;
import com.cimi.teams.context.domain.ContextScopeType;
import com.cimi.teams.context.infrastructure.ContextItemEntity;
import com.cimi.teams.context.infrastructure.ContextItemMapper;
import com.cimi.teams.context.infrastructure.ContextSummaryEntity;
import com.cimi.teams.context.infrastructure.ContextSummaryMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 共享上下文应用服务（实现 {@link ContextFacade}，覆盖 CX-001 ~ CX-003）。
 *
 * <p>负责会话分段摘要的查询与替代式写入，以及作用域共享上下文条目的查询与新增。
 */
@Service
public class ContextApplicationService implements ContextFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String SQL_LIMIT_ONE = "LIMIT 1";
  private static final String COLUMN_CONVERSATION_ID = "conversation_id";
  private static final String COLUMN_SUPERSEDED = "superseded";
  private static final String COLUMN_TO_SEQ = "to_seq";

  private final ContextSummaryMapper summaryMapper;
  private final ContextItemMapper itemMapper;

  /**
   * 构造共享上下文应用服务。
   *
   * @param summaryMapper 会话分段摘要 Mapper
   * @param itemMapper 共享上下文条目 Mapper
   */
  public ContextApplicationService(
      ContextSummaryMapper summaryMapper, ContextItemMapper itemMapper) {
    this.summaryMapper = Objects.requireNonNull(summaryMapper);
    this.itemMapper = Objects.requireNonNull(itemMapper);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public Optional<ContextSummaryDto> getLatestSummary(String conversationId) {
    String validConvId = ContextPolicy.validateConversationId(conversationId);
    LambdaQueryWrapper<ContextSummaryEntity> wrapper =
        new LambdaQueryWrapper<ContextSummaryEntity>()
            .eq(ContextSummaryEntity::getConversationId, validConvId)
            .eq(ContextSummaryEntity::getSuperseded, Boolean.FALSE)
            .orderByDesc(ContextSummaryEntity::getToSeq)
            .orderByDesc(ContextSummaryEntity::getCreateTime)
            .last(SQL_LIMIT_ONE);
    ContextSummaryEntity entity = summaryMapper.selectOne(wrapper);
    return Optional.ofNullable(entity).map(this::toSummaryDto);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public ContextSummaryDto upsertSummary(UpsertContextSummaryCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "写入会话摘要请求不能为空");
    }
    String validConvId = ContextPolicy.validateConversationId(command.conversationId());
    ContextPolicy.validateSeqRange(command.fromSeq(), command.toSeq());
    String validSummary = ContextPolicy.validateSummary(command.summary());
    String validModel =
        ContextPolicy.validateOptionalText(
            command.model(), "摘要模型标识", ContextPolicy.MAX_MODEL_LENGTH);

    // 将同会话下已被新摘要覆盖的历史有效摘要置为 superseded = true
    UpdateWrapper<ContextSummaryEntity> supersedeWrapper =
        new UpdateWrapper<ContextSummaryEntity>()
            .eq(COLUMN_CONVERSATION_ID, validConvId)
            .eq(COLUMN_SUPERSEDED, Boolean.FALSE)
            .le(COLUMN_TO_SEQ, command.toSeq())
            .set(COLUMN_SUPERSEDED, Boolean.TRUE);
    summaryMapper.update(null, supersedeWrapper);

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    ContextSummaryEntity entity = new ContextSummaryEntity();
    entity.setId(IdGenerator.nextId());
    entity.setConversationId(validConvId);
    entity.setFromSeq(command.fromSeq());
    entity.setToSeq(command.toSeq());
    entity.setSummary(validSummary);
    entity.setModel(validModel);
    entity.setSuperseded(Boolean.FALSE);
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    summaryMapper.insert(entity);

    return toSummaryDto(entity);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public List<ContextItemDto> listContextItems(String scopeType, String scopeId) {
    ContextScopeType parsedScope = ContextScopeType.parse(scopeType);
    String validScopeId = ContextPolicy.validateScopeId(scopeId);
    LambdaQueryWrapper<ContextItemEntity> wrapper =
        new LambdaQueryWrapper<ContextItemEntity>()
            .eq(ContextItemEntity::getScopeType, parsedScope.name())
            .eq(ContextItemEntity::getScopeId, validScopeId)
            .orderByDesc(ContextItemEntity::getCreateTime)
            .orderByDesc(ContextItemEntity::getId);
    List<ContextItemEntity> entities = itemMapper.selectList(wrapper);
    if (entities == null || entities.isEmpty()) {
      return List.of();
    }
    return entities.stream().map(this::toItemDto).toList();
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public ContextItemDto addContextItem(AddContextItemCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "新增上下文条目请求不能为空");
    }
    ContextScopeType scopeType = ContextScopeType.parse(command.scopeType());
    String validScopeId = ContextPolicy.validateScopeId(command.scopeId());
    ContextItemType itemType = ContextItemType.parse(command.itemType());
    String validTitle = ContextPolicy.validateTitle(command.title());
    String validContent = ContextPolicy.validateContent(command.content());
    String validRefType =
        ContextPolicy.validateOptionalText(
            command.refType(), "关联对象类型", ContextPolicy.MAX_REF_TYPE_LENGTH);
    String validRefId =
        ContextPolicy.validateOptionalText(command.refId(), "关联对象 ID", ContextPolicy.MAX_ID_LENGTH);

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    ContextItemEntity entity = new ContextItemEntity();
    entity.setId(IdGenerator.nextId());
    entity.setScopeType(scopeType.name());
    entity.setScopeId(validScopeId);
    entity.setItemType(itemType.name());
    entity.setTitle(validTitle);
    entity.setContent(validContent);
    entity.setRefType(validRefType);
    entity.setRefId(validRefId);
    entity.setVersion(ContextPolicy.INITIAL_ITEM_VERSION);
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    itemMapper.insert(entity);

    return toItemDto(entity);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public ConversationContextDto getConversationContext(String conversationId) {
    String validConvId = ContextPolicy.validateConversationId(conversationId);
    ContextSummaryDto latestSummary = getLatestSummary(validConvId).orElse(null);
    List<ContextItemDto> items =
        listContextItems(ContextScopeType.CONVERSATION.name(), validConvId);
    return new ConversationContextDto(validConvId, latestSummary, items);
  }

  private ContextSummaryDto toSummaryDto(ContextSummaryEntity entity) {
    return new ContextSummaryDto(
        entity.getId(),
        entity.getConversationId(),
        entity.getFromSeq() == null ? 0L : entity.getFromSeq(),
        entity.getToSeq() == null ? 0L : entity.getToSeq(),
        entity.getSummary(),
        entity.getModel(),
        Boolean.TRUE.equals(entity.getSuperseded()),
        entity.getCreateTime(),
        entity.getUpdateTime());
  }

  private ContextItemDto toItemDto(ContextItemEntity entity) {
    return new ContextItemDto(
        entity.getId(),
        entity.getScopeType(),
        entity.getScopeId(),
        entity.getItemType(),
        entity.getTitle(),
        entity.getContent(),
        entity.getRefType(),
        entity.getRefId(),
        entity.getVersion() == null ? ContextPolicy.INITIAL_ITEM_VERSION : entity.getVersion(),
        entity.getCreateTime(),
        entity.getUpdateTime());
  }
}
