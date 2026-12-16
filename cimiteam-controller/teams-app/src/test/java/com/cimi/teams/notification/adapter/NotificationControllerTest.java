package com.cimi.teams.notification.adapter;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.notification.api.NotificationDto;
import com.cimi.teams.notification.api.UnreadCountDto;
import com.cimi.teams.notification.application.NotificationApplicationService;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link NotificationController} REST 接口单元测试。 */
class NotificationControllerTest {

  private NotificationApplicationService notificationService;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    notificationService = mock(NotificationApplicationService.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    NotificationController controller =
        new NotificationController(notificationService, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void listMyNotificationsReturnsCursorPageEnvelope() throws Exception {
    NotificationDto dto =
        new NotificationDto(
            "n1",
            "u1",
            "TODO",
            "TODO_ASSIGNED",
            "HIGH",
            "审批待办",
            "请审批任务 #1",
            "TODO",
            "t1",
            "/todos/t1",
            false,
            null,
            LocalDateTime.of(2026, 12, 12, 10, 0, 0));
    when(notificationService.listMyNotifications(
            eq("u1"), eq("TODO"), eq(true), eq("cur1"), eq(10)))
        .thenReturn(CursorPageResponse.of(List.of(dto), "cur2", true));

    mockMvc
        .perform(
            get("/api/v1/me/notifications")
                .param("category", "TODO")
                .param("unreadOnly", "true")
                .param("cursor", "cur1")
                .param("limit", "10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.items[0].id").value("n1"))
        .andExpect(jsonPath("$.data.items[0].category").value("TODO"))
        .andExpect(jsonPath("$.data.nextCursor").value("cur2"))
        .andExpect(jsonPath("$.data.hasMore").value(true));
  }

  @Test
  void countUnreadReturnsOverflowInfo() throws Exception {
    when(notificationService.countUnread("u1")).thenReturn(new UnreadCountDto(99, true, "99+"));

    mockMvc
        .perform(get("/api/v1/me/notifications/unread-count"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.unreadCount").value(99))
        .andExpect(jsonPath("$.data.unreadOverflow").value(true))
        .andExpect(jsonPath("$.data.displayText").value("99+"));
  }

  @Test
  void markReadAndMarkAllReadEndpointsWork() throws Exception {
    NotificationDto readDto =
        new NotificationDto(
            "n1",
            "u1",
            "TODO",
            "TODO_ASSIGNED",
            "NORMAL",
            "审批待办",
            "请审批任务 #1",
            "TODO",
            "t1",
            "/todos/t1",
            true,
            LocalDateTime.of(2026, 12, 12, 10, 5, 0),
            LocalDateTime.of(2026, 12, 12, 10, 0, 0));
    when(notificationService.markRead("u1", "n1")).thenReturn(readDto);
    when(notificationService.markAllRead("u1")).thenReturn(5);

    mockMvc
        .perform(post("/api/v1/me/notifications/n1:read"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("n1"))
        .andExpect(jsonPath("$.data.read").value(true));

    mockMvc
        .perform(post("/api/v1/me/notifications:readAll"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.updatedCount").value(5));
  }

  @Test
  void markReadCrossUserReturns403() throws Exception {
    when(notificationService.markRead("u1", "n99"))
        .thenThrow(new BizException(CommonErrorCode.COMMON_4030, "无权操作他人通知"));

    mockMvc
        .perform(post("/api/v1/me/notifications/n99:read"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("COMMON_4030"));
  }
}
