package com.cimi.teams.notification.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.notification.api.NotificationDto;
import com.cimi.teams.notification.api.UnreadCountDto;
import com.cimi.teams.notification.application.NotificationApplicationService;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 站内通知 REST 控制器（{@code phase1-api.md §13}，NT-002）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。所有接口均基于当前登录用户身份执行，严禁跨用户访问。
 */
@RestController
@RequestMapping("/api/v1/me")
@ConditionalOnTeamsRole(TeamsRole.API)
public class NotificationController {

  private final NotificationApplicationService notificationService;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造站内通知控制器。
   *
   * @param notificationService 站内通知应用服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public NotificationController(
      NotificationApplicationService notificationService, CurrentUserResolver currentUserResolver) {
    this.notificationService = notificationService;
    this.currentUserResolver = currentUserResolver;
  }

  /**
   * 游标分页查询当前用户的站内通知列表（NT-002）。
   *
   * @param category 可选通知类别筛选（{@code TODO}/{@code MENTION}/{@code TASK}/{@code APPROVAL}/{@code
   *     SYSTEM}）
   * @param unreadOnly 是否仅返回未读通知
   * @param cursor 可选下一页游标
   * @param limit 可选分页大小（默认 20，最大 100）
   * @return 游标分页通知响应
   */
  @GetMapping("/notifications")
  public ApiResponse<CursorPageResponse<NotificationDto>> listMyNotifications(
      @RequestParam(name = "category", required = false) String category,
      @RequestParam(name = "unreadOnly", required = false) Boolean unreadOnly,
      @RequestParam(name = "cursor", required = false) String cursor,
      @RequestParam(name = "limit", required = false) Integer limit) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        notificationService.listMyNotifications(
            principal.userId(), category, unreadOnly, cursor, limit));
  }

  /**
   * 查询当前用户的未读通知数（遵循 99 上限与溢出标志，NT-002）。
   *
   * @return 未读计数响应
   */
  @GetMapping("/notifications/unread-count")
  public ApiResponse<UnreadCountDto> countUnread() {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(notificationService.countUnread(principal.userId()));
  }

  /**
   * 将单条通知标记为已读（NT-002）。
   *
   * @param id 通知主键 ID
   * @return 已读后的通知详情
   */
  @PostMapping("/notifications/{id}:read")
  public ApiResponse<NotificationDto> markRead(@PathVariable("id") String id) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(notificationService.markRead(principal.userId(), id));
  }

  /**
   * 将当前用户的全部未读通知标记为已读（NT-002）。
   *
   * @return 本次标记为已读的条数
   */
  @PostMapping("/notifications:readAll")
  public ApiResponse<MarkAllReadResponse> markAllRead() {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    int updated = notificationService.markAllRead(principal.userId());
    return ApiResponse.ok(new MarkAllReadResponse(updated));
  }
}
