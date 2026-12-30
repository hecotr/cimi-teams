package com.cimi.teams.org.application;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.org.domain.TeamMemberRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberRemovedEvent;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MembershipInvitations {
  private final JdbcTemplate db;
  private final ProjectFacade projects;
  private final IamFacade users;
  private final OrgApplicationService teams;

  public MembershipInvitations(
      JdbcTemplate db, ProjectFacade projects, IamFacade users, OrgApplicationService teams) {
    this.db = db;
    this.projects = projects;
    this.users = users;
    this.teams = teams;
  }

  public record Invitation(
      String id,
      String projectId,
      String projectName,
      String teamId,
      String teamName,
      String userId,
      String displayName,
      String role,
      String invitedBy,
      LocalDateTime createTime,
      String status) {}

  private List<Invitation> query(String condition, Object... parameters) {
    return db.query(
        "select * from org_membership_invitation where is_delete=0 and " + condition,
        (r, n) -> {
          String project = r.getString("project_id");
          String team = r.getString("team_id");
          String user = r.getString("user_id");
          return new Invitation(
              r.getString("id"),
              project,
              projects.findById(project).map(p -> p.name()).orElse(""),
              team,
              team == null ? null : teams.findTeamById(team).map(t -> t.name()).orElse(""),
              user,
              users.findUserById(user).map(u -> u.displayName()).orElse(user),
              r.getString("member_role"),
              r.getString("create_by"),
              r.getTimestamp("create_time").toLocalDateTime(),
              r.getString("status"));
        },
        parameters);
  }

  private String managedProject(String actor, String project, String team) {
    if (team == null) {
      if (!projects.hasProjectAdminRole(project, actor))
        throw new BizException(CommonErrorCode.COMMON_4030);
      return project;
    }
    var summary = teams.getTeamDetail(team, actor, false);
    var manager = teams.findHumanMember(team, actor);
    if (summary.directAgentId() != null
        || manager.isEmpty()
        || !"ACTIVE".equals(manager.get().status())
        || !TeamMemberRole.fromCode(manager.get().teamRole()).canManageTeam())
      throw new BizException(CommonErrorCode.COMMON_4030);
    return summary.projectId();
  }

  public List<Invitation> incoming(String actor, boolean team) {
    var pending =
        query(
            "user_id=? and status='PENDING' and (team_id is not null)=? order by create_time",
            actor,
            team);
    return pending.stream()
        .filter(
            i ->
                i.teamId() == null
                    ? !projects.isProjectMember(i.projectId(), actor)
                    : projects.isContributor(i.projectId(), actor)
                        && !teams.isTeamMember(i.teamId(), actor))
        .toList();
  }

  public List<Invitation> sent(String actor, String project, String team) {
    String id = managedProject(actor, project, team);
    return query(
        "project_id=? and team_id is not distinct from ? and status='PENDING' order by create_time",
        id,
        team);
  }

  @Transactional
  public Invitation send(String actor, String project, String team, String user, String role) {
    String id = managedProject(actor, project, team);
    var workspace = projects.requireActiveProject(id);
    users.requireActiveUser(user);
    if (!Set.of("MEMBER", "VIEWER", "ADMIN").contains(role)
        || (team != null && !"MEMBER".equals(role)))
      throw new BizException(CommonErrorCode.COMMON_4000, "邀请角色无效");
    if ("ADMIN".equals(role) && !workspace.ownerUserId().equals(actor))
      throw new BizException(CommonErrorCode.COMMON_4030);
    if (team != null) {
      teams.requireActiveTeam(team);
      if (!projects.isContributor(id, user))
        throw new BizException(CommonErrorCode.COMMON_4030, "请先加入工作空间");
    }
    if (team == null ? projects.isProjectMember(id, user) : teams.isTeamMember(team, user))
      throw new BizException(CommonErrorCode.COMMON_4091, "对方已经是成员");
    db.update(
        """
        insert into org_membership_invitation
        (id,project_id,team_id,user_id,member_role,status,create_by,update_by)
        values (?,?,?,?,?,'PENDING',?,?) on conflict do nothing
        """,
        IdGenerator.nextId(),
        id,
        team,
        user,
        role,
        actor,
        actor);
    var rows =
        query(
            "project_id=? and team_id is not distinct from ? and user_id=? and status='PENDING'",
            id,
            team,
            user);
    if (rows.size() != 1 || !role.equals(rows.get(0).role()))
      throw new BizException(CommonErrorCode.COMMON_4090, "邀请已变更，请刷新后重试");
    return rows.get(0);
  }

  @Transactional
  public void revoke(String actor, String project, String team, String id) {
    String workspace = managedProject(actor, project, team);
    int changed =
        db.update(
            """
        update org_membership_invitation set status='REVOKED',update_by=?,update_time=now()
        where id=? and project_id=? and team_id is not distinct from ? and status='PENDING' and is_delete=0
        """,
            actor,
            id,
            workspace,
            team);
    if (changed != 1) throw new BizException(CommonErrorCode.COMMON_4090, "邀请已处理，请刷新");
  }

  @Transactional
  @EventListener
  public void closeInvitations(ProjectMemberRemovedEvent event) {
    db.update(
        """
        update org_membership_invitation set status='REVOKED',update_by=?,update_time=now()
        where project_id=? and (user_id=? or create_by=?) and status='PENDING' and is_delete=0
        """,
        event.operatorUserId(),
        event.projectId(),
        event.removedUserId(),
        event.removedUserId());
  }

  @Transactional
  public void respond(String actor, String id, boolean accept) {
    var rows = query("id=? and user_id=? for update", id, actor);
    if (rows.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4040);
    var invite = rows.get(0);
    String status = accept ? "ACCEPTED" : "DECLINED";
    if (status.equals(invite.status())) return;
    if (!"PENDING".equals(invite.status()))
      throw new BizException(CommonErrorCode.COMMON_4090, "邀请已失效");
    if (accept) {
      users.requireActiveUser(actor);
      users.requireActiveUser(invite.invitedBy());
      var workspace = projects.requireActiveProject(invite.projectId());
      if (invite.teamId() == null) {
        if ("ADMIN".equals(invite.role()) && !workspace.ownerUserId().equals(invite.invitedBy()))
          throw new BizException(CommonErrorCode.COMMON_4030, "请当前工作空间负责人重新邀请");
        projects.acceptInvitation(invite.projectId(), actor, invite.role(), invite.invitedBy());
      } else {
        teams.requireActiveTeam(invite.teamId());
        if (!projects.isContributor(invite.projectId(), actor))
          throw new BizException(CommonErrorCode.COMMON_4030);
        var person = new AddTeamMemberItem("HUMAN", actor, null, null, "MEMBER", null);
        teams.addMembers(invite.teamId(), invite.invitedBy(), false, List.of(person));
      }
    }
    db.update(
        "update org_membership_invitation set status=?,update_by=?,update_time=now() where id=?",
        status,
        actor,
        id);
  }
}
