package com.cimi.teams.definition.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.Roundtable;
import com.cimi.teams.definition.api.Stage;
import com.cimi.teams.definition.api.TaskDefaults;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamProvisioning;
import com.cimi.teams.org.api.TeamProvisioning.Slot;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class TeamTemplates {
  public record Draft(
      List<Slot> roles,
      String mode,
      List<Stage> stages,
      List<String> reviewers,
      Roundtable roundtable,
      TaskDefaults defaults,
      Map<String, List<String>> autonomy) {}

  public record Revision(String id, String name, String visibility, int version, Draft draft) {}

  public record Save(String sourceTeam, String name, String visibility, int expectedVersion) {}

  public record Instantiate(int version, String name, Map<String, String> bindings) {}

  private final OrgFacade org;
  private final TeamProvisioning provisioning;
  private final ProjectFacade projects;
  private final DefinitionFacade definitions;
  private final WorkflowPublisher workflows;
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final AuditFacade audit;

  public TeamTemplates(
      OrgFacade org,
      TeamProvisioning provisioning,
      ProjectFacade projects,
      DefinitionFacade definitions,
      WorkflowPublisher workflows,
      JdbcTemplate db,
      ObjectMapper json,
      AuditFacade audit) {
    this.org = org;
    this.provisioning = provisioning;
    this.projects = projects;
    this.definitions = definitions;
    this.workflows = workflows;
    this.db = db;
    this.json = json;
    this.audit = audit;
  }

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "无权访问团队模板");
  }

  private static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "模板已变化或角色无法映射");
  }

  private void requireProject(String project, String actor) {
    projects.requireActiveProject(project);
    if (!projects.isProjectMember(project, actor)) throw denied();
  }

  private void log(String action, String actor, String id, String team, int version) {
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            action,
            "TEAM_TEMPLATE",
            id,
            team,
            "version=" + version,
            null,
            "WEB",
            null,
            "SUCCESS"));
  }

  private static List<String> remap(List<String> source, Map<String, String> keys) {
    return source.stream()
        .map(
            id -> {
              String key = keys.get(id);
              if (key == null) throw conflict();
              return key;
            })
        .toList();
  }

  private static Roundtable remap(Roundtable table, Map<String, String> keys) {
    return table == null ? null : new Roundtable(remap(table.participants(), keys), table.rounds());
  }

  @Transactional(readOnly = true)
  public Draft copy(String team, String actor) {
    var source = org.requireActiveTeam(team);
    if (!actor.equals(source.ownerUserId())) throw denied();
    requireProject(source.projectId(), actor);
    // 仅复制显式结构化规则，不序列化原团队快照、Agent 配置或运行数据。
    var roles = new ArrayList<Slot>();
    Map<String, String> keys = new HashMap<>();
    for (var member : org.listActiveMembers(team)) {
      String key = "role-" + (roles.size() + 1);
      String type = actor.equals(member.userId()) ? "OWNER" : member.memberType();
      roles.add(
          new Slot(
              key,
              type,
              "AGENT".equals(type) ? member.displayName() : null,
              member.responsibility(),
              member.leader()));
      keys.put(member.id(), key);
    }
    if (roles.stream().noneMatch(s -> "OWNER".equals(s.type()))) throw denied();
    var def = definitions.getEffectiveDefinitionForTeam(team);
    String v = def.versionId();
    var policy = workflows.taskPolicy(v);
    var table = "ROUNDTABLE".equals(def.mode()) ? workflows.roundtable(v) : null;
    return new Draft(
        List.copyOf(roles),
        def.mode(),
        workflows.stages(v),
        remap(workflows.reviewers(v), keys),
        remap(table, keys),
        policy.defaults(),
        policy.autonomy());
  }

  @Transactional
  public Revision save(String id, Save input, String actor) {
    if (input == null
        || input.name() == null
        || input.name().isBlank()
        || input.name().strip().length() > 64
        || !("PRIVATE".equals(input.visibility()) || "PROJECT".equals(input.visibility()))
        || input.sourceTeam() == null
        || input.sourceTeam().isBlank())
      throw new BizException(CommonErrorCode.COMMON_4000, "请指定源团队、模板名称和可见范围");
    String project = org.requireActiveTeam(input.sourceTeam()).projectId();
    Draft draft = copy(input.sourceTeam(), actor);
    if (id == null) {
      if (input.expectedVersion() != 0) throw conflict();
      id = IdGenerator.nextId();
      db.update(
          "insert into def_team_template(id,project_id,owner_user_id,visibility,create_by,update_by) values(?,?,?,?,?,?)",
          id,
          project,
          actor,
          input.visibility(),
          actor,
          actor);
    } else if (db.update(
            """
    update def_team_template set visibility=?,version=version+1,update_by=?,update_time=now()
    where id=? and project_id=? and owner_user_id=? and version=? and is_delete=0
    """,
            input.visibility(),
            actor,
            id,
            project,
            actor,
            input.expectedVersion())
        != 1) throw conflict();
    int version = input.expectedVersion() + 1;
    db.update(
        """
    insert into def_team_template_revision(id,template_id,version,name,configuration,create_by,update_by)
    values(?,?,?,?,cast(? as jsonb),?,?)
    """,
        IdGenerator.nextId(),
        id,
        version,
        input.name().strip(),
        json.writeValueAsString(draft),
        actor,
        actor);
    log("template.save", actor, id, input.sourceTeam(), version);
    return new Revision(id, input.name().strip(), input.visibility(), version, draft);
  }

  private static final String READ =
      """
   select t.id,r.name,t.visibility,r.version,r.configuration::text,t.project_id
   from def_team_template t join def_team_template_revision r on r.template_id=t.id
   where t.is_delete=0 and r.is_delete=0
   """;

  private Revision revision(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
    return new Revision(
        rs.getString(1),
        rs.getString(2),
        rs.getString(3),
        rs.getInt(4),
        json.readValue(rs.getString(5), Draft.class));
  }

  public List<Revision> list(String project, String actor) {
    requireProject(project, actor);
    return db.query(
        READ
            + " and t.project_id=? and (t.owner_user_id=? or t.visibility='PROJECT') and t.version=r.version order by t.update_time desc,t.id",
        this::revision,
        project,
        actor);
  }

  public List<Revision> history(String project, String id, String actor) {
    requireProject(project, actor);
    return db.query(
        READ + " and t.project_id=? and t.id=? and t.owner_user_id=? order by r.version desc",
        this::revision,
        project,
        id,
        actor);
  }

  @Transactional
  public void remove(String project, String id, int version, String actor) {
    requireProject(project, actor);
    if (db.update(
            "update def_team_template set is_delete=1,update_time=now(),update_by=? where project_id=? and id=? and owner_user_id=? and version=? and is_delete=0",
            actor,
            project,
            id,
            actor,
            version)
        != 1) throw conflict();
    log("template.delete", actor, id, null, version);
  }

  @Transactional
  public TeamSummaryDto instantiate(String project, String id, Instantiate input, String actor) {
    requireProject(project, actor);
    var rev =
        db
            .query(
                READ
                    + """
     and t.id=? and t.project_id=? and (t.owner_user_id=? or t.visibility='PROJECT')
     and r.version=t.version for share of t
     """,
                this::revision,
                id,
                project,
                actor)
            .stream()
            .findFirst()
            .orElseThrow(TeamTemplates::denied);
    if (input == null || input.version() != rev.version()) throw conflict();
    var result = materialize(project, input.name(), actor, rev.draft(), input.bindings());
    log("template.instantiate", actor, id, result.id(), rev.version());
    return result;
  }

  TeamSummaryDto materialize(
      String project, String name, String actor, Draft draft, Map<String, String> bindings) {
    var created = provisioning.create(project, name, actor, draft.roles(), bindings);
    var members = created.memberIds();
    workflows.publish(
        created.teamId(),
        new WorkflowPublisher.Publish(
            "模板协作-" + created.teamId(),
            0,
            "",
            draft.stages(),
            draft.mode(),
            remap(draft.reviewers(), members),
            draft.autonomy(),
            draft.defaults(),
            remap(draft.roundtable(), members)),
        actor);
    return provisioning.confirm(created.teamId(), actor);
  }
}
