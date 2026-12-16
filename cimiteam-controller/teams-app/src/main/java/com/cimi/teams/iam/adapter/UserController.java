package com.cimi.teams.iam.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.iam.api.UserDetailDto;
import com.cimi.teams.iam.api.UserSummaryDto;
import com.cimi.teams.iam.application.IamApplicationService;
import com.cimi.teams.iam.domain.BuiltinRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.permission.TeamsPermissionEvaluator;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户检索、详情与停用控制器（ACC-006、ACC-009）。
 *
 * <p>仅在 {@link TeamsRole#API} 角色启用时注册，严格对齐 {@code phase1-api.md} 的路径与响应规范。
 */
@RestController
@RequestMapping("/api/v1/users")
@ConditionalOnTeamsRole(TeamsRole.API)
public class UserController {

  private static final int DEFAULT_LIMIT = 20;

  private final IamApplicationService iamApplicationService;
  private final CurrentUserResolver currentUserResolver;
  private final TeamsPermissionEvaluator permissionEvaluator;

  /**
   * 构造用户控制器。
   *
   * @param iamApplicationService IAM 应用服务
   * @param currentUserResolver 当前登录用户解析器
   * @param permissionEvaluator 平台权限评估器
   */
  public UserController(
      IamApplicationService iamApplicationService,
      CurrentUserResolver currentUserResolver,
      TeamsPermissionEvaluator permissionEvaluator) {
    this.iamApplicationService =
        Objects.requireNonNull(iamApplicationService, "iamApplicationService must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
    this.permissionEvaluator =
        Objects.requireNonNull(permissionEvaluator, "permissionEvaluator must not be null");
  }

  /**
   * 按关键字或部门检索活跃用户（ACC-006）。
   *
   * @param keyword 姓名或工号关键字（可选）
   * @param department 部门筛选（可选）
   * @param limit 返回上限（默认 20，最大 100）
   * @return 匹配的用户摘要列表
   */
  @GetMapping
  public ApiResponse<List<UserSummaryDto>> searchUsers(
      @RequestParam(value = "keyword", required = false) String keyword,
      @RequestParam(value = "department", required = false) String department,
      @RequestParam(value = "limit", required = false) Integer limit) {
    currentUserResolver.requireCurrentUser();
    int effectiveLimit = limit == null ? DEFAULT_LIMIT : limit;
    return ApiResponse.ok(iamApplicationService.searchUsers(keyword, department, effectiveLimit));
  }

  /**
   * 获取指定用户详情（ACC-006）。
   *
   * @param id 用户 ID
   * @return 用户详情
   */
  @GetMapping("/{id}")
  public ApiResponse<UserDetailDto> getUserDetail(@PathVariable("id") String id) {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(iamApplicationService.getUserDetail(id));
  }

  /**
   * 停用指定用户并触发停用联动（ACC-009）。
   *
   * <p>需要具备 {@code SUPER_ADMIN}、{@code PLATFORM_ADMIN} 或 {@code ADMIN} 平台角色。
   *
   * @param id 目标用户 ID
   * @param request 停用请求体（可选）
   * @return 停用后的用户摘要
   */
  @PostMapping("/{id}:disable")
  public ApiResponse<UserSummaryDto> disableUser(
      @PathVariable("id") String id,
      @Valid @RequestBody(required = false) DisableUserRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    if (!canManageUsers(principal)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "无权执行用户停用操作");
    }
    String reason = request == null ? null : request.reason();
    return ApiResponse.ok(iamApplicationService.disableUser(id, reason));
  }

  private boolean canManageUsers(TeamsPrincipal principal) {
    for (String role : BuiltinRole.USER_MANAGE_ROLES) {
      if (permissionEvaluator.hasRole(principal, role)) {
        return true;
      }
    }
    return false;
  }
}
