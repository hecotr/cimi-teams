package com.cimi.teams.org.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.org.api.TeamRestored;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.project.api.ProjectFacade;
import java.util.List;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class TeamGovernance {
  private final OrgApplicationService org;
  private final ProjectFacade projects;
  private final JdbcTemplate db;
  private final ApplicationEventPublisher events;
  private final AuditFacade audit;
  private final ObjectMapper json;

  public TeamGovernance(
      OrgApplicationService org,
      ProjectFacade projects,
      JdbcTemplate db,
      ApplicationEventPublisher events,
      AuditFacade audit,
      ObjectMapper json) {
    this.org = org;
    this.projects = projects;
    this.db = db;
    this.events = events;
    this.audit = audit;
    this.json = json;
  }

  private TeamSummaryDto owned(String team, String actor, boolean admin, int version) {
    var t = org.getTeamDetail(team, actor, admin);
    if (!admin && !actor.equals(t.ownerUserId()))
      throw new BizException(CommonErrorCode.COMMON_4030);
    if (t.version() != version) throw new BizException(CommonErrorCode.COMMON_4090);
    projects.requireActiveProject(t.projectId());
    return t;
  }

  private void log(String actor, String team, String action, String summary) {
    audit.record(
        new RecordAuditCommand(
            actor, "USER", null, action, "TEAM", team, team, summary, null, "WEB", null,
            "SUCCESS"));
  }

  @Transactional
  public TeamSummaryDto restore(String team, String actor, boolean admin, int version) {
    owned(team, actor, admin, version);
    if (db.update(
            """
 update org_team set status=coalesce(status_before_archive,'DISABLED'),status_before_archive=null,
 archived_at=null,version=version+1,update_by=?,update_time=now()
 where id=? and version=? and is_delete=0 and status='ARCHIVED'
 """,
            actor,
            team,
            version)
        != 1) throw new BizException(CommonErrorCode.COMMON_4091, "团队未归档或版本冲突");
    events.publishEvent(new TeamRestored(team));
    log(actor, team, "team.restore", "version=" + version);
    return org.getTeamDetail(team, actor, admin);
  }

  @Transactional
  public TeamSummaryDto transfer(
      String team, String target, String actor, boolean admin, int version) {
    var t = owned(team, actor, admin, version);
    if ("ARCHIVED".equals(t.status())
        || t.ownerUserId().equals(target)
        || !projects.isProjectMember(t.projectId(), target))
      throw new BizException(CommonErrorCode.COMMON_4091, "目标必须为其他有效项目成员");
    if (db.update(
            "update org_team set owner_user_id=?,version=version+1,update_time=now(),update_by=? where id=? and version=? and is_delete=0",
            target,
            actor,
            team,
            version)
        != 1) throw new BizException(CommonErrorCode.COMMON_4090);
    if (db.update(
            """
 update org_team_member set team_role=case when user_id=? then 'OWNER' else 'ADMIN' end,
 version=version+1,update_time=now(),update_by=? where team_id=? and member_type='HUMAN'
 and is_delete=0 and ((user_id=? and status='ACTIVE') or (user_id=? and status in ('ACTIVE','PAUSED') and team_role='OWNER'))
 """,
            target,
            actor,
            team,
            target,
            t.ownerUserId())
        != 2) throw new BizException(CommonErrorCode.COMMON_4091, "请检查原负责人及目标成员状态");
    events.publishEvent(new com.cimi.teams.org.api.TeamOwnerChanged(team, actor));
    log(actor, team, "team.transfer", t.ownerUserId() + " -> " + target);
    return org.getTeamDetail(team, actor, admin);
  }

  public record Diff(
      String from, String to, List<String> changedSections, List<String> changedMembers) {}

  public Diff compare(String team, String from, String to, String actor, boolean admin) {
    var left = json.readTree(org.getVersionDetail(team, from, actor, admin).snapshot());
    var right = json.readTree(org.getVersionDetail(team, to, actor, admin).snapshot());
    var sections =
        List.of("team", "collabDefinitionId", "members").stream()
            .filter(k -> !Objects.equals(left.get(k), right.get(k)))
            .toList();
    var members = new java.util.TreeMap<String, tools.jackson.databind.JsonNode>();
    for (var m : left.path("members")) members.put(m.path("memberId").asString(), m);
    for (var m : right.path("members")) {
      var id = m.path("memberId").asString();
      if (m.equals(members.get(id))) members.remove(id);
      else members.put(id, m);
    }
    return new Diff(from, to, sections, List.copyOf(members.keySet()));
  }
}
