package com.cimi.teams.notification.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.notification.api.NotificationCreatedEvent;
import com.cimi.teams.notification.api.NotificationDto;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.SendNotificationCommand;
import com.cimi.teams.notification.api.UnreadCountDto;
import com.cimi.teams.notification.domain.NotificationCategory;
import com.cimi.teams.notification.domain.NotificationPriority;
import com.cimi.teams.notification.domain.NotificationText;
import com.cimi.teams.notification.domain.NotificationUnreadPolicy;
import com.cimi.teams.notification.infrastructure.NotificationEntity;
import com.cimi.teams.notification.infrastructure.NotificationMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 站内通知应用服务（实现 {@link NotificationFacade} 与 NT-001 ~ NT-003 用例）。
 *
 * <p>负责发送站内通知并发布 {@link NotificationCreatedEvent}、按类别/已读筛选游标分页查询、单条与全部标记已读及未读计数统计。
 */
@Service
public class NotificationApplicationService implements NotificationFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final int ZERO_UNREAD = 0;
  private static final String COLUMN_USER_ID = "user_id";
  private static final String COLUMN_IS_READ = "is_read";
  private static final String COLUMN_READ_AT = "read_at";

  private final NotificationTemplates templates;
  private final NotificationMapper notificationMapper;
  private final ApplicationEventPublisher eventPublisher;

  /**
   * 构造站内通知应用服务。
   *
   * @param notificationMapper 通知持久化 Mapper
   * @param templates 通知模板
   * @param eventPublisher Spring 领域事件发布器
   */
  public NotificationApplicationService(
      NotificationMapper notificationMapper,
      ApplicationEventPublisher eventPublisher,
      NotificationTemplates templates) {
    this.templates = Objects.requireNonNull(templates);
    this.notificationMapper = Objects.requireNonNull(notificationMapper);
    this.eventPublisher = Objects.requireNonNull(eventPublisher);
  }

  /**
   * {@inheritDoc}
   *
   * <p>事务提交后由下游 WebSocket 网关监听 {@link NotificationCreatedEvent} 推送 {@code NOTIFY} 帧。
   */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public NotificationDto sendNotification(SendNotificationCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "发送通知请求不能为空");
    }
    String userId = NotificationUnreadPolicy.validateUserId(command.userId());
    NotificationCategory category = NotificationCategory.parse(command.category());
    NotificationPriority priority = NotificationPriority.parseOrDefault(command.priority());
    String type = NotificationUnreadPolicy.validateType(command.type());
    String title = NotificationUnreadPolicy.validateTitle(command.title());
    String body = NotificationUnreadPolicy.validateBody(command.body());
    String refType =
        NotificationUnreadPolicy.validateOptionalText(
            command.refType(), "关联对象类型", NotificationUnreadPolicy.MAX_REF_TYPE_LENGTH);
    String refId =
        NotificationUnreadPolicy.validateOptionalText(
            command.refId(), "关联对象 ID", NotificationUnreadPolicy.MAX_REF_ID_LENGTH);
    String link =
        NotificationUnreadPolicy.validateOptionalText(
            command.link(), "跳转链接", NotificationUnreadPolicy.MAX_LINK_LENGTH);

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    NotificationEntity entity = new NotificationEntity();
    entity.setId(IdGenerator.nextId());
    entity.setUserId(userId);
    entity.setCategory(category.name());
    entity.setType(type);
    entity.setPriority(priority.name());
    var original = new NotificationText(title, body);
    var rendered =
        templates.active(category.name(), type).map(t -> t.render(type, original)).orElse(original);
    entity.setTitle(rendered.title());
    entity.setBody(rendered.body());
    entity.setRefType(refType);
    entity.setRefId(refId);
    entity.setLink(link);
    entity.setIsRead(NotificationEntity.IS_READ_FALSE);
    entity.setReadAt(null);
    entity.setCreateTime(now);
    entity.setUpdateTime(now);

    notificationMapper.insert(entity);

    eventPublisher.publishEvent(
        NotificationCreatedEvent.of(
            entity.getId(),
            entity.getUserId(),
            entity.getCategory(),
            entity.getType(),
            entity.getPriority(),
            entity.getTitle(),
            entity.getRefType(),
            entity.getRefId(),
            entity.getLink()));

    return toDto(entity);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public UnreadCountDto countUnread(String userId) {
    String normalizedUserId = NotificationUnreadPolicy.validateUserId(userId);
    LambdaQueryWrapper<NotificationEntity> wrapper =
        new LambdaQueryWrapper<NotificationEntity>()
            .eq(NotificationEntity::getUserId, normalizedUserId)
            .eq(NotificationEntity::getIsRead, NotificationEntity.IS_READ_FALSE);
    Long count = notificationMapper.selectCount(wrapper);
    long rawCount = count == null ? ZERO_UNREAD : count;
    return new UnreadCountDto(
        NotificationUnreadPolicy.capDisplayCount(rawCount),
        NotificationUnreadPolicy.isOverflow(rawCount),
        NotificationUnreadPolicy.formatBadgeText(rawCount));
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public CursorPageResponse<NotificationDto> listMyNotifications(
      String userId, String category, Boolean unreadOnly, String cursor, Integer limit) {
    String normalizedUserId = NotificationUnreadPolicy.validateUserId(userId);
    int effectiveLimit = NotificationUnreadPolicy.normalizeLimit(limit);

    LambdaQueryWrapper<NotificationEntity> wrapper =
        new LambdaQueryWrapper<NotificationEntity>()
            .eq(NotificationEntity::getUserId, normalizedUserId);

    if (category != null && !category.isBlank()) {
      NotificationCategory parsedCategory = NotificationCategory.parse(category);
      wrapper.eq(NotificationEntity::getCategory, parsedCategory.name());
    }
    if (Boolean.TRUE.equals(unreadOnly)) {
      wrapper.eq(NotificationEntity::getIsRead, NotificationEntity.IS_READ_FALSE);
    }
    if (cursor != null && !cursor.isBlank()) {
      NotificationUnreadPolicy.CursorToken token = NotificationUnreadPolicy.decodeCursor(cursor);
      wrapper.and(
          w ->
              w.lt(NotificationEntity::getCreateTime, token.createTime())
                  .or(
                      tie ->
                          tie.eq(NotificationEntity::getCreateTime, token.createTime())
                              .lt(NotificationEntity::getId, token.id())));
    }

    wrapper
        .orderByDesc(NotificationEntity::getCreateTime)
        .orderByDesc(NotificationEntity::getId)
        .last("LIMIT " + (effectiveLimit + 1));

    List<NotificationEntity> rows = notificationMapper.selectList(wrapper);
    if (rows == null || rows.isEmpty()) {
      return CursorPageResponse.empty();
    }

    boolean hasMore = rows.size() > effectiveLimit;
    List<NotificationEntity> pageRows = hasMore ? rows.subList(0, effectiveLimit) : rows;
    List<NotificationDto> items =
        pageRows.stream().map(NotificationApplicationService::toDto).toList();

    String nextCursor = null;
    if (hasMore) {
      NotificationEntity lastItem = pageRows.get(pageRows.size() - 1);
      if (lastItem.getCreateTime() != null && lastItem.getId() != null) {
        nextCursor =
            NotificationUnreadPolicy.encodeCursor(lastItem.getCreateTime(), lastItem.getId());
      }
    }
    return CursorPageResponse.of(items, nextCursor, hasMore);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public NotificationDto markRead(String userId, String notificationId) {
    String normalizedUserId = NotificationUnreadPolicy.validateUserId(userId);
    String normalizedId = NotificationUnreadPolicy.validateNotificationId(notificationId);

    NotificationEntity entity = notificationMapper.selectById(normalizedId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "通知不存在");
    }
    if (!normalizedUserId.equals(entity.getUserId())) {
      throw new BizException(CommonErrorCode.COMMON_4030, "无权操作他人通知");
    }
    if (Integer.valueOf(NotificationEntity.IS_READ_TRUE).equals(entity.getIsRead())) {
      return toDto(entity);
    }

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    entity.setIsRead(NotificationEntity.IS_READ_TRUE);
    entity.setReadAt(now);
    notificationMapper.updateById(entity);
    return toDto(entity);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public int markAllRead(String userId) {
    String normalizedUserId = NotificationUnreadPolicy.validateUserId(userId);
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    UpdateWrapper<NotificationEntity> wrapper =
        new UpdateWrapper<NotificationEntity>()
            .eq(COLUMN_USER_ID, normalizedUserId)
            .eq(COLUMN_IS_READ, NotificationEntity.IS_READ_FALSE)
            .set(COLUMN_IS_READ, NotificationEntity.IS_READ_TRUE)
            .set(COLUMN_READ_AT, now);
    return notificationMapper.update(null, wrapper);
  }

  private static NotificationDto toDto(NotificationEntity entity) {
    boolean isRead = Integer.valueOf(NotificationEntity.IS_READ_TRUE).equals(entity.getIsRead());
    return new NotificationDto(
        entity.getId(),
        entity.getUserId(),
        entity.getCategory(),
        entity.getType(),
        entity.getPriority(),
        entity.getTitle(),
        entity.getBody(),
        entity.getRefType(),
        entity.getRefId(),
        entity.getLink(),
        isRead,
        entity.getReadAt(),
        entity.getCreateTime());
  }
}
