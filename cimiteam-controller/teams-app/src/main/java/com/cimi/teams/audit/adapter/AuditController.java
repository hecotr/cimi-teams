package com.cimi.teams.audit.adapter;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.AuditLogDto;
import com.cimi.teams.audit.api.AuditQuery;
import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计日志管理端 REST 控制器（AD-009）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配，提供按操作人、资源、动作、团队、结果与时间区间检索审计日志的能力。
 */
@RestController
@RequestMapping("/api/v1/admin")
@ConditionalOnTeamsRole(TeamsRole.API)
public class AuditController {

  private final AuditFacade auditFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造审计日志控制器。
   *
   * @param auditFacade 审计日志门面
   * @param currentUserResolver 当前登录主体解析器
   */
  public AuditController(AuditFacade auditFacade, CurrentUserResolver currentUserResolver) {
    this.auditFacade = Objects.requireNonNull(auditFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 多维检索审计日志列表（AD-009）。
   *
   * @param actorId 可选操作人 ID
   * @param resourceType 可选资源类型
   * @param resourceId 可选资源 ID
   * @param action 可选动作编码
   * @param teamId 可选团队 ID
   * @param result 可选执行结果（{@code SUCCESS}/{@code DENIED}/{@code FAILED}）
   * @param fromTime 可选起始时间（ISO-8601 本地时间）
   * @param toTime 可选结束时间（ISO-8601 本地时间）
   * @param limit 可选返回条数上限（默认 50，最大 200）
   * @return 审计日志列表响应
   */
  @GetMapping("/audit-logs")
  public ApiResponse<List<AuditLogDto>> listAuditLogs(
      @RequestParam(name = "actorId", required = false) String actorId,
      @RequestParam(name = "resourceType", required = false) String resourceType,
      @RequestParam(name = "resourceId", required = false) String resourceId,
      @RequestParam(name = "action", required = false) String action,
      @RequestParam(name = "teamId", required = false) String teamId,
      @RequestParam(name = "result", required = false) String result,
      @RequestParam(name = "fromTime", required = false)
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime fromTime,
      @RequestParam(name = "toTime", required = false)
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          LocalDateTime toTime,
      @RequestParam(name = "limit", required = false) Integer limit) {
    var user = currentUserResolver.requireCurrentUser();
    if (!user.hasRole(com.cimi.teams.platform.security.principal.TeamsPrincipal.ROLE_SUPER_ADMIN)
        && !user.hasRole("AUDITOR"))
      throw new com.cimi.teams.platform.core.error.BizException(
          com.cimi.teams.platform.core.error.CommonErrorCode.COMMON_4030);
    AuditQuery query =
        new AuditQuery(
            actorId, resourceType, resourceId, action, teamId, result, fromTime, toTime, limit);
    return ApiResponse.ok(auditFacade.listAuditLogs(query));
  }
}
