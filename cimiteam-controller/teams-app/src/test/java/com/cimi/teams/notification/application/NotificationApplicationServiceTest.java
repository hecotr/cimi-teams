package com.cimi.teams.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.notification.api.NotificationCreatedEvent;
import com.cimi.teams.notification.api.NotificationDto;
import com.cimi.teams.notification.api.SendNotificationCommand;
import com.cimi.teams.notification.api.UnreadCountDto;
import com.cimi.teams.notification.infrastructure.NotificationEntity;
import com.cimi.teams.notification.infrastructure.NotificationMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** {@link NotificationApplicationService} 单元测试。 */
class NotificationApplicationServiceTest {

  private NotificationMapper notificationMapper;
  private ApplicationEventPublisher eventPublisher;
  private NotificationApplicationService service;

  @BeforeEach
  void setUp() {
    notificationMapper = mock(NotificationMapper.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    service =
        new NotificationApplicationService(
            notificationMapper, eventPublisher, mock(NotificationTemplates.class));
  }

  @Test
  void sendNotificationPersistsEntityAndPublishesCreatedEvent() {
    when(notificationMapper.insert(any(NotificationEntity.class))).thenReturn(1);

    SendNotificationCommand command =
        new SendNotificationCommand(
            "user-1",
            "todo",
            "TODO_ASSIGNED",
            "HIGH",
            "  待办审批提醒  ",
            "  Agent 请求合并代码  ",
            "TODO",
            "todo-100",
            "/todos/todo-100");

    NotificationDto dto = service.sendNotification(command);

    assertThat(dto.id()).isNotBlank();
    assertThat(dto.userId()).isEqualTo("user-1");
    assertThat(dto.category()).isEqualTo("TODO");
    assertThat(dto.type()).isEqualTo("TODO_ASSIGNED");
    assertThat(dto.priority()).isEqualTo("HIGH");
    assertThat(dto.title()).isEqualTo("待办审批提醒");
    assertThat(dto.body()).isEqualTo("Agent 请求合并代码");
    assertThat(dto.refType()).isEqualTo("TODO");
    assertThat(dto.refId()).isEqualTo("todo-100");
    assertThat(dto.link()).isEqualTo("/todos/todo-100");
    assertThat(dto.read()).isFalse();
    assertThat(dto.readAt()).isNull();
    assertThat(dto.createTime()).isNotNull();

    ArgumentCaptor<NotificationEntity> entityCaptor =
        ArgumentCaptor.forClass(NotificationEntity.class);
    verify(notificationMapper).insert(entityCaptor.capture());
    assertThat(entityCaptor.getValue().getIsRead()).isEqualTo(NotificationEntity.IS_READ_FALSE);

    ArgumentCaptor<NotificationCreatedEvent> eventCaptor =
        ArgumentCaptor.forClass(NotificationCreatedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    NotificationCreatedEvent event = eventCaptor.getValue();
    assertThat(event.eventType()).isEqualTo(NotificationCreatedEvent.EVENT_TYPE);
    assertThat(event.notificationId()).isEqualTo(dto.id());
    assertThat(event.userId()).isEqualTo("user-1");
    assertThat(event.category()).isEqualTo("TODO");
    assertThat(event.type()).isEqualTo("TODO_ASSIGNED");
    assertThat(event.priority()).isEqualTo("HIGH");
    assertThat(event.title()).isEqualTo("待办审批提醒");
    assertThat(event.refType()).isEqualTo("TODO");
    assertThat(event.refId()).isEqualTo("todo-100");
    assertThat(event.link()).isEqualTo("/todos/todo-100");
  }

  @Test
  void sendNotificationRejectsBlankTitleOrBody() {
    SendNotificationCommand blankTitle =
        new SendNotificationCommand(
            "user-1", "SYSTEM", "GUARD_BLOCKED", null, " ", "内容", null, null, null);
    assertThatThrownBy(() -> service.sendNotification(blankTitle))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    SendNotificationCommand blankBody =
        new SendNotificationCommand(
            "user-1", "SYSTEM", "GUARD_BLOCKED", null, "标题", "", null, null, null);
    assertThatThrownBy(() -> service.sendNotification(blankBody))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    verify(notificationMapper, never()).insert(any(NotificationEntity.class));
    verify(eventPublisher, never()).publishEvent(any());
  }

  @Test
  void listMyNotificationsSupportsCursorPaginationAndFilters() {
    LocalDateTime t1 = LocalDateTime.of(2026, 12, 12, 12, 0, 0);
    LocalDateTime t2 = LocalDateTime.of(2026, 12, 12, 11, 0, 0);
    LocalDateTime t3 = LocalDateTime.of(2026, 12, 12, 10, 0, 0);

    NotificationEntity e1 = sampleEntity("n1", "user-1", "MENTION", false, t1);
    NotificationEntity e2 = sampleEntity("n2", "user-1", "MENTION", false, t2);
    NotificationEntity e3 = sampleEntity("n3", "user-1", "MENTION", false, t3);

    when(notificationMapper.selectList(any())).thenReturn(List.of(e1, e2, e3));

    CursorPageResponse<NotificationDto> page =
        service.listMyNotifications("user-1", "MENTION", true, null, 2);

    assertThat(page.items()).hasSize(2);
    assertThat(page.items().get(0).id()).isEqualTo("n1");
    assertThat(page.items().get(1).id()).isEqualTo("n2");
    assertThat(page.hasMore()).isTrue();
    assertThat(page.nextCursor()).isNotBlank();
  }

  @Test
  void listMyNotificationsReturnsNoNextCursorWhenEndReached() {
    LocalDateTime t1 = LocalDateTime.of(2026, 12, 12, 12, 0, 0);
    NotificationEntity e1 = sampleEntity("n1", "user-1", "TASK", true, t1);
    when(notificationMapper.selectList(any())).thenReturn(List.of(e1));

    CursorPageResponse<NotificationDto> page =
        service.listMyNotifications("user-1", null, false, null, 20);

    assertThat(page.items()).hasSize(1);
    assertThat(page.items().get(0).read()).isTrue();
    assertThat(page.hasMore()).isFalse();
    assertThat(page.nextCursor()).isNull();
  }

  @Test
  void countUnreadApplies99CapAndOverflowFlag() {
    when(notificationMapper.selectCount(any())).thenReturn(15L);
    UnreadCountDto normal = service.countUnread("user-1");
    assertThat(normal.unreadCount()).isEqualTo(15);
    assertThat(normal.unreadOverflow()).isFalse();
    assertThat(normal.displayText()).isEqualTo("15");

    when(notificationMapper.selectCount(any())).thenReturn(128L);
    UnreadCountDto overflow = service.countUnread("user-1");
    assertThat(overflow.unreadCount()).isEqualTo(99);
    assertThat(overflow.unreadOverflow()).isTrue();
    assertThat(overflow.displayText()).isEqualTo("99+");
  }

  @Test
  void markReadUpdatesUnreadNotificationAndIsIdempotent() {
    LocalDateTime created = LocalDateTime.of(2026, 12, 12, 9, 0, 0);
    NotificationEntity unread = sampleEntity("n1", "user-1", "TODO", false, created);
    when(notificationMapper.selectById("n1")).thenReturn(unread);
    when(notificationMapper.updateById(any(NotificationEntity.class))).thenReturn(1);

    NotificationDto updated = service.markRead("user-1", "n1");
    assertThat(updated.read()).isTrue();
    assertThat(updated.readAt()).isNotNull();
    verify(notificationMapper).updateById(unread);

    NotificationEntity alreadyRead = sampleEntity("n2", "user-1", "TODO", true, created);
    when(notificationMapper.selectById("n2")).thenReturn(alreadyRead);

    NotificationDto idempotent = service.markRead("user-1", "n2");
    assertThat(idempotent.read()).isTrue();
    verify(notificationMapper, never()).updateById(alreadyRead);
  }

  @Test
  void markReadRejectsNotFoundAndCrossUserAccess() {
    when(notificationMapper.selectById("missing")).thenReturn(null);
    assertThatThrownBy(() -> service.markRead("user-1", "missing"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4040);

    NotificationEntity otherUsersNotification =
        sampleEntity("n9", "user-2", "APPROVAL", false, LocalDateTime.of(2026, 12, 12, 8, 0, 0));
    when(notificationMapper.selectById("n9")).thenReturn(otherUsersNotification);

    assertThatThrownBy(() -> service.markRead("user-1", "n9"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4030);
    verify(notificationMapper, never()).updateById(any(NotificationEntity.class));
  }

  @Test
  void markAllReadUpdatesAllUnreadForUser() {
    when(notificationMapper.update(isNull(), any())).thenReturn(7);

    int updated = service.markAllRead("user-1");

    assertThat(updated).isEqualTo(7);
    verify(notificationMapper).update(isNull(), any());
  }

  private static NotificationEntity sampleEntity(
      String id, String userId, String category, boolean read, LocalDateTime createTime) {
    NotificationEntity entity = new NotificationEntity();
    entity.setId(id);
    entity.setUserId(userId);
    entity.setCategory(category);
    entity.setType("TODO_ASSIGNED");
    entity.setPriority("NORMAL");
    entity.setTitle("测试标题");
    entity.setBody("测试正文");
    entity.setRefType("TODO");
    entity.setRefId("ref-1");
    entity.setLink("/todos/ref-1");
    entity.setIsRead(read ? NotificationEntity.IS_READ_TRUE : NotificationEntity.IS_READ_FALSE);
    entity.setReadAt(read ? createTime.plusMinutes(5) : null);
    entity.setCreateTime(createTime);
    return entity;
  }
}
