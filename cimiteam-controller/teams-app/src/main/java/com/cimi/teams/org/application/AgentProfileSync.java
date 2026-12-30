package com.cimi.teams.org.application;

import com.cimi.teams.agent.api.AgentProfileChanged;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.SendNotificationCommand;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AgentProfileSync {
  private final com.cimi.teams.agent.api.AgentFacade agents;
  private final JdbcTemplate db;
  private final NotificationFacade notifications;
  private final OrgApplicationService org;

  public AgentProfileSync(
      JdbcTemplate db,
      NotificationFacade notifications,
      OrgApplicationService org,
      com.cimi.teams.agent.api.AgentFacade agents) {
    this.agents = agents;
    this.db = db;
    this.notifications = notifications;
    this.org = org;
  }

  private record Member(String team, String id, String owner, String name, String status) {}

  @EventListener
  public void synchronize(AgentProfileChanged event) {
    var members =
        db.query(
            """
 select t.id,m.id,t.owner_user_id,m.display_name,m.status from org_team_member m join org_team t on t.id=m.team_id
 where m.agent_definition_id=? and m.member_type='AGENT' and m.is_delete=0 and m.status in ('ACTIVE','PAUSED')
 and t.status<>'ARCHIVED' and t.is_delete=0 order by t.id,m.id for update of m
 """,
            (r, n) ->
                new Member(
                    r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5)),
            event.definitionId());
    for (var m : members) {
      boolean disabled = "DISABLED".equals(event.status());
      if (disabled && "ACTIVE".equals(m.status()))
        org.pauseMember(m.team(), m.id(), "SYSTEM", true, "Agent 已停用");
      notifications.sendNotification(
          new SendNotificationCommand(
              m.owner(),
              "SYSTEM",
              "AGENT_PROFILE_CHANGED",
              disabled ? "HIGH" : "NORMAL",
              "Agent 配置变更",
              m.name() + " · v" + event.version() + " · " + event.status() + "，请复核团队成员配置。",
              "TEAM",
              m.team(),
              null));
    }
  }

  @EventListener
  public void checkAdded(com.cimi.teams.org.api.TeamMemberAddedEvent event) {
    if (!"AGENT".equals(event.memberType())) return;
    var scope = requireActive(event.agentDefinitionId()).scope();
    if (scope != null && !scope.visibleTo(event.projectId(), event.operatorUserId()))
      throw new com.cimi.teams.platform.core.error.BizException(
          com.cimi.teams.platform.core.error.CommonErrorCode.COMMON_4030, "无权在此工作空间添加该 Bot");
  }

  @EventListener
  public void checkResumed(com.cimi.teams.org.api.TeamMemberPausedEvent event) {
    if (!event.paused()) requireActive(event.agentDefinitionId());
  }

  private com.cimi.teams.agent.api.AgentProfileDto requireActive(String id) {
    return agents
        .findActiveProfile(id)
        .orElseThrow(
            () ->
                new com.cimi.teams.platform.core.error.BizException(
                    com.cimi.teams.platform.core.error.CommonErrorCode.COMMON_4090,
                    "Agent 已停用或不存在"));
  }
}
