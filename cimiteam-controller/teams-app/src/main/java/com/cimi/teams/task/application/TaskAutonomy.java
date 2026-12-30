package com.cimi.teams.task.application;

import com.cimi.teams.definition.api.AutonomyPolicy;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.TaskDefaults;
import com.cimi.teams.definition.api.WorkflowVersions;
import com.cimi.teams.im.api.ParticipationMode;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.task.domain.AcceptanceMode;
import com.cimi.teams.task.infrastructure.TaskEntity;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class TaskAutonomy {
  private final DefinitionFacade definitions;
  private final WorkflowVersions versions;
  private final OrgFacade org;

  public TaskAutonomy(DefinitionFacade definitions, WorkflowVersions versions, OrgFacade org) {
    this.definitions = definitions;
    this.versions = versions;
    this.org = org;
  }

  public record Creation(String version, TaskDefaults defaults) {
    AcceptanceMode acceptanceMode(String requested) {
      return AcceptanceMode.fromName(
          requested == null || requested.isBlank() ? defaults.acceptanceMode() : requested);
    }

    String completionCriteria(String requested) {
      return requested == null ? defaults.completionCriteria() : requested;
    }
  }

  public Creation creation(
      String team, TaskEntity parent, String actor, String assignee, List<String> dependencies) {
    String version =
        parent == null
            ? definitions.getEffectiveDefinitionForTeam(team).versionId()
            : versionOf(parent);
    var snapshot = versions.taskPolicy(version);
    var policy = snapshot.autonomy();
    var member = resolve(team, actor);
    if (parent != null && "AGENT".equals(member.memberType()))
      ParticipationMode.parse(parent.getParticipationMode()).requireWrite();
    check(member, policy.get(parent == null ? AutonomyPolicy.CREATE : AutonomyPolicy.SPLIT));
    if (assignee != null && !assignee.isBlank()) check(member, policy.get(AutonomyPolicy.ASSIGN));
    if (dependencies != null && !dependencies.isEmpty())
      check(member, policy.get(AutonomyPolicy.DEPENDENCY));
    return new Creation(version, snapshot.defaults());
  }

  public void require(TaskEntity task, String actor, String action) {
    require(task, resolve(task.getTeamId(), actor), action);
  }

  public void require(TaskEntity task, TeamMemberDto member, String action) {
    if ("AGENT".equals(member.memberType()))
      ParticipationMode.parse(task.getParticipationMode()).requireWrite();
    check(member, versions.taskPolicy(versionOf(task)).autonomy().get(action));
  }

  private String versionOf(TaskEntity task) {
    return task.getWorkflowVersionId() == null
        ? definitions.getBuiltinDefaultDefinition().versionId()
        : task.getWorkflowVersionId();
  }

  private TeamMemberDto resolve(String team, String actor) {
    return org.findHumanMember(team, actor)
        .or(() -> org.findMemberById(team, actor))
        .orElseThrow(this::denied);
  }

  private void check(TeamMemberDto member, List<String> allowed) {
    if (!"ACTIVE".equals(member.status()) || "OBSERVER".equals(member.teamRole())) throw denied();
    var roles = new HashSet<String>();
    roles.add("ANY_MEMBER");
    roles.add(member.teamRole());
    if (member.leader()) roles.add("LEADER");
    if ("HUMAN".equals(member.memberType())) roles.add("HUMAN_MEMBER");
    if ("AGENT".equals(member.memberType())) roles.add("AGENT");
    if (allowed == null || allowed.stream().noneMatch(roles::contains)) throw denied();
  }

  private BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "协作定义不允许当前成员执行此操作");
  }
}
