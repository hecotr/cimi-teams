package com.cimi.teams.admin.adapter;

import com.cimi.teams.admin.api.AdminConfigFacade;
import com.cimi.teams.admin.api.SysConfigDto;
import com.cimi.teams.admin.api.UpsertSysConfigCommand;
import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台系统配置 REST 控制器（AD-007 / AD-011）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。提供系统配置列表查询、按键读取与幂等更新接口。
 */
@RestController
@RequestMapping("/api/v1/admin")
@ConditionalOnTeamsRole(TeamsRole.API)
public class AdminController {

  private final AdminConfigFacade adminConfigFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造管理后台系统配置控制器。
   *
   * @param adminConfigFacade 系统配置门面服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public AdminController(
      AdminConfigFacade adminConfigFacade, CurrentUserResolver currentUserResolver) {
    this.adminConfigFacade = Objects.requireNonNull(adminConfigFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 查询系统配置列表，支持按前缀筛选（AD-011）。
   *
   * @param prefix 可选配置键前缀
   * @return 系统配置列表
   */
  @GetMapping("/configs")
  public ApiResponse<List<SysConfigDto>> listConfigs(
      @RequestParam(name = "prefix", required = false) String prefix) {
    requireSuperAdmin();
    return ApiResponse.ok(adminConfigFacade.listConfigs(prefix));
  }

  /**
   * 新增或更新系统配置项（AD-007 / AD-011）。
   *
   * @param request 配置写入请求体
   * @return 更新后的系统配置项
   */
  @PutMapping("/configs")
  public ApiResponse<SysConfigDto> upsertConfig(@RequestBody UpsertSysConfigRequest request) {
    TeamsPrincipal principal = requireSuperAdmin();
    if (request == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求体不能为空");
    }
    SysConfigDto saved =
        adminConfigFacade.upsertConfig(
            new UpsertSysConfigCommand(
                request.key(),
                request.value(),
                request.description(),
                request.expectedVersion(),
                principal.userId()));
    return ApiResponse.ok(saved);
  }

  /**
   * 按配置键读取单个系统配置项（AD-011）。
   *
   * @param key 配置键
   * @return 匹配的系统配置项
   */
  @GetMapping("/configs/{key}")
  public ApiResponse<SysConfigDto> getConfig(@PathVariable("key") String key) {
    requireSuperAdmin();
    SysConfigDto config =
        adminConfigFacade
            .findConfigByKey(key)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "系统配置不存在: " + key));
    return ApiResponse.ok(config);
  }

  private TeamsPrincipal requireSuperAdmin() {
    var user = currentUserResolver.requireCurrentUser();
    if (!user.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new BizException(CommonErrorCode.COMMON_4030);
    return user;
  }
}
