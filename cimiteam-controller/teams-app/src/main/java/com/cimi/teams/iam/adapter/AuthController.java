package com.cimi.teams.iam.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.iam.api.UserDetailDto;
import com.cimi.teams.iam.api.WsTicketIssueResult;
import com.cimi.teams.iam.application.IamApplicationService;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证与 WebSocket 票据控制器（ACC-004、ACC-008）。
 *
 * <p>仅在 {@link TeamsRole#API} 角色启用时注册。同时兼容 {@code /api/v1/auth/me} 与 {@code /api/v1/me}、{@code
 * /api/v1/auth/ws-ticket} 与 {@code /api/v1/ws/ticket} 路由约定。
 */
@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class AuthController {

  private final IamApplicationService iamApplicationService;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造认证控制器。
   *
   * @param iamApplicationService IAM 应用服务
   * @param currentUserResolver 当前登录用户解析器
   */
  public AuthController(
      IamApplicationService iamApplicationService, CurrentUserResolver currentUserResolver) {
    this.iamApplicationService =
        Objects.requireNonNull(iamApplicationService, "iamApplicationService must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 获取当前登录用户信息、平台角色与权限点（ACC-004）。
   *
   * @return 当前用户详情统一响应
   */
  @GetMapping({"/api/v1/auth/me", "/api/v1/me"})
  public ApiResponse<UserDetailDto> me() {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(iamApplicationService.getCurrentUserProfile(principal.userId()));
  }

  /**
   * 签发 WebSocket 一次性连接票据（ACC-008，30 秒有效）。
   *
   * @return 票据与接入地址统一响应
   */
  @PostMapping({"/api/v1/auth/ws-ticket", "/api/v1/ws/ticket"})
  public ApiResponse<WsTicketIssueResult> issueWsTicket() {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(iamApplicationService.issueWsTicket(principal.userId()));
  }
}
