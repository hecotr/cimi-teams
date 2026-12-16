package com.cimi.teams.admin.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.grant.api.GrantAdministration;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminOperations {
  private final TaskFacade tasks;
  private final OrgFacade org;
  private final BudgetFacade budgets;
  private final GrantAdministration grants;
  private final AuditFacade audit;

  public AdminOperations(
      TaskFacade tasks,
      OrgFacade org,
      BudgetFacade budgets,
      GrantAdministration grants,
      AuditFacade audit) {
    this.tasks = tasks;
    this.org = org;
    this.budgets = budgets;
    this.grants = grants;
    this.audit = audit;
  }

  public record Overview(TeamSummaryDto team, UsageSummaryDto usage) {}

  public enum Action {
    PAUSE,
    CANCEL
  }

  private void check(TeamsPrincipal user) {
    if (!user.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new BizException(CommonErrorCode.COMMON_4030);
  }

  public List<Overview> teams(TeamsPrincipal user) {
    check(user);
    return org.allTeams().stream()
        .map(t -> new Overview(t, budgets.summarizeTeamUsage(t.id())))
        .toList();
  }

  public List<GrantAdministration.Entry> grants(TeamsPrincipal user) {
    check(user);
    return grants.active();
  }

  public TaskDto task(String id, TeamsPrincipal user) {
    check(user);
    return tasks.findTaskById(id).orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
  }

  private void reason(String value) {
    if (value == null || value.isBlank() || value.length() > 512)
      throw new BizException(CommonErrorCode.COMMON_4000, "请输入操作原因");
  }

  @Transactional
  public TaskDto control(
      String id, Action action, String reason, int version, TeamsPrincipal user) {
    check(user);
    reason(reason);
    var result =
        switch (action) {
          case PAUSE -> tasks.pauseTask(id, reason, version, user.userId());
          case CANCEL -> tasks.cancelTask(id, reason, version, user.userId());
        };
    audit.record(
        new RecordAuditCommand(
            user.userId(),
            "USER",
            null,
            "admin." + action.name(),
            "TASK",
            id,
            result.teamId(),
            reason,
            null,
            "WEB",
            null,
            "SUCCESS"));
    return result;
  }

  @Transactional
  public void revoke(
      GrantAdministration.Type type, String id, String team, String reason, TeamsPrincipal user) {
    check(user);
    reason(reason);
    if (grants.active().stream()
        .noneMatch(g -> g.type() == type && g.id().equals(id) && g.teamId().equals(team)))
      throw new BizException(CommonErrorCode.COMMON_4040);
    grants.revoke(type, id, team, user.userId());
    audit.record(
        new RecordAuditCommand(
            user.userId(),
            "USER",
            null,
            "admin.revoke",
            type.name(),
            id,
            team,
            reason,
            null,
            "WEB",
            null,
            "SUCCESS"));
  }
}
