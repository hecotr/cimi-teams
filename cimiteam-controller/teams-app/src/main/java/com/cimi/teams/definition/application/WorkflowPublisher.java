package com.cimi.teams.definition.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.definition.api.AutonomyPolicy;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.Roundtable;
import com.cimi.teams.definition.api.Stage;
import com.cimi.teams.definition.api.StageExitPolicy;
import com.cimi.teams.definition.api.TaskDefaults;
import com.cimi.teams.definition.api.WorkflowVersions;
import com.cimi.teams.definition.domain.CollabMode;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class WorkflowPublisher implements WorkflowVersions {
  private final AuditFacade audit;
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final DefinitionFacade definitions;
  private final ObjectMapper json;

  public WorkflowPublisher(
      AuditFacade audit,
      JdbcTemplate db,
      OrgFacade org,
      DefinitionFacade definitions,
      ObjectMapper json) {
    this.audit = audit;
    this.db = db;
    this.org = org;
    this.definitions = definitions;
    this.json = json;
  }

  public record Publish(
      String name,
      Integer expectedVersion,
      String instructions,
      List<Stage> stages,
      String mode,
      List<String> reviewers,
      Map<String, List<String>> autonomyPolicy,
      TaskDefaults taskDefaults,
      Roundtable roundtable) {
    public Publish(
        String name,
        Integer expectedVersion,
        String instructions,
        List<Stage> stages,
        String mode,
        List<String> reviewers,
        Map<String, List<String>> autonomyPolicy,
        TaskDefaults taskDefaults) {
      this(
          name,
          expectedVersion,
          instructions,
          stages,
          mode,
          reviewers,
          autonomyPolicy,
          taskDefaults,
          null);
    }

    public Publish(
        String name,
        Integer expectedVersion,
        String instructions,
        List<Stage> stages,
        String mode,
        List<String> reviewers,
        Map<String, List<String>> autonomyPolicy) {
      this(name, expectedVersion, instructions, stages, mode, reviewers, autonomyPolicy, null);
    }

    public Publish(
        String name,
        Integer expectedVersion,
        String instructions,
        List<Stage> stages,
        String mode,
        List<String> reviewers) {
      this(name, expectedVersion, instructions, stages, mode, reviewers, null);
    }

    public Publish(String name, Integer expectedVersion, String instructions, List<Stage> stages) {
      this(name, expectedVersion, instructions, stages, "STAGED", List.of());
    }

    public Publish {
      if (mode == null) mode = "STAGED";
      if (reviewers == null) reviewers = List.of();
    }
  }

  private record Prepared(
      CollabDefinitionDto current, int teamVersion, CollabMode mode, TaskPolicy policy) {}

  public record Editor(
      tools.jackson.databind.JsonNode schema, int expectedVersion, Map<String, String> agents) {}

  private static final tools.jackson.databind.JsonNode SCHEMA = readSchema();

  private static tools.jackson.databind.JsonNode readSchema() {
    try (var input =
        new org.springframework.core.io.ClassPathResource("definition/workflow.schema.json")
            .getInputStream()) {
      return tools.jackson.databind.json.JsonMapper.builder().build().readTree(input);
    } catch (java.io.IOException e) {
      throw new IllegalStateException("Missing workflow schema", e);
    }
  }

  public Editor editor(String teamId, String actor) {
    requireOwner(teamId, actor);
    var current = definitions.getEffectiveDefinitionForTeam(teamId);
    var agents =
        org.listActiveMembers(teamId).stream()
            .filter(m -> "AGENT".equals(m.memberType()) && "ACTIVE".equals(m.status()))
            .collect(java.util.stream.Collectors.toMap(m -> m.id(), m -> m.displayName()));
    return new Editor(SCHEMA.deepCopy(), current.builtin() ? 0 : current.versionNo(), agents);
  }

  public TaskPolicy preview(String teamId, Publish input, String actor) {
    return prepare(teamId, input, actor).policy();
  }

  int requireOwner(String teamId, String actor) {
    var team =
        org.findTeamById(teamId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "团队不存在"));
    if (!team.ownerUserId().equals(actor))
      throw new BizException(CommonErrorCode.COMMON_4030, "仅团队所有者可管理协作定义");
    if (!"ACTIVE".equals(team.status()))
      throw new BizException(CommonErrorCode.COMMON_4090, "团队未启用");
    return team.version();
  }

  private Prepared prepare(String teamId, Publish input, String actor) {
    int teamVersion = requireOwner(teamId, actor);
    if (input == null) throw new BizException(CommonErrorCode.COMMON_4000, "协作定义不能为空");
    CollabMode mode;
    try {
      mode = CollabMode.fromCode(input.mode());
    } catch (IllegalArgumentException e) {
      throw new BizException(CommonErrorCode.COMMON_4000, "无效协作模式");
    }
    var agents =
        org.listActiveMembers(teamId).stream()
            .filter(m -> "AGENT".equals(m.memberType()) && "ACTIVE".equals(m.status()))
            .map(m -> m.id())
            .toList();
    var table = input.roundtable();
    if (mode == CollabMode.ROUNDTABLE) {
      if (table == null
          || table.rounds() < 1
          || table.participants() == null
          || table.participants().size() < 2
          || table.participants().stream().anyMatch(java.util.Objects::isNull)
          || !agents.containsAll(table.participants())
          || table.participants().stream().distinct().count() != table.participants().size())
        throw new BizException(CommonErrorCode.COMMON_4000, "圆桌需要至少两名不重复的本团队活跃 Agent 和正整数轮次");
    } else if (table != null) throw new BizException(CommonErrorCode.COMMON_4000, "非圆桌模式不能设置圆桌参数");
    if (input.reviewers().stream().anyMatch(java.util.Objects::isNull)
        || !agents.containsAll(input.reviewers())
        || input.reviewers().stream().distinct().count() != input.reviewers().size())
      throw new BizException(CommonErrorCode.COMMON_4000, "验收成员必须是本团队不重复的活跃 Agent");
    if (input.name() == null
        || input.name().isBlank()
        || input.name().length() > 64
        || input.expectedVersion() == null
        || input.stages() == null
        || (mode == CollabMode.STAGED) == input.stages().isEmpty()
        || input.stages().stream()
            .anyMatch(s -> s == null || s.name() == null || s.name().isBlank())
        || input.stages().stream().map(s -> s.name().strip()).distinct().count()
            != input.stages().size())
      throw new BizException(CommonErrorCode.COMMON_4000, "请提供名称、预期版本及不重复的阶段");
    for (Stage stage : input.stages()) {
      if (stage.exitHook() != null) StageExitPolicy.allows(stage.exitHook(), false, 0L);
    }
    var current = definitions.getEffectiveDefinitionForTeam(teamId);
    int expected = current.builtin() ? 0 : current.versionNo();
    if (input.expectedVersion() != expected) throw conflict();
    if (Boolean.TRUE.equals(
        db.queryForObject(
            """
            select exists(select 1 from def_collab_definition
              where name=? and is_delete=0 and (team_id is null or team_id=?) and id<>?)
            """,
            Boolean.class,
            input.name().strip(),
            teamId,
            current.builtin() ? "" : current.definitionId()))) throw conflict();
    var old = taskPolicy(current.versionId());
    var defaults = input.taskDefaults() == null ? old.defaults() : input.taskDefaults();
    if (!java.util.Set.of("SELF", "MANUAL").contains(defaults.acceptanceMode()))
      throw new BizException(CommonErrorCode.COMMON_4000, "无效的默认验收方式");
    return new Prepared(
        current,
        teamVersion,
        mode,
        new TaskPolicy(AutonomyPolicy.merge(old.autonomy(), input.autonomyPolicy()), defaults));
  }

  @Transactional(rollbackFor = Exception.class)
  public CollabDefinitionDto publish(String teamId, Publish input, String actor) {
    var prepared = prepare(teamId, input, actor);
    var current = prepared.current();
    int expected = input.expectedVersion();
    var mode = prepared.mode();
    String id = current.builtin() ? IdGenerator.nextId() : current.definitionId();
    org.bindWorkflow(teamId, id, actor, prepared.teamVersion());
    try {
      if (current.builtin()) {
        db.update(
            "insert into def_collab_definition(id,team_id,name,create_by,update_by) values(?,?,?,?,?)",
            id,
            teamId,
            input.name().strip(),
            actor,
            actor);
      } else if (db.update(
"""
update def_collab_definition set name=?,current_version_no=current_version_no+1,version=version+1,update_by=?,update_time=now()
where id=? and team_id=? and current_version_no=? and is_delete=0
""",
              input.name().strip(),
              actor,
              id,
              teamId,
              expected)
          != 1) throw conflict();
      int inserted =
          db.update(
"""
insert into def_collab_definition_version(id,definition_id,version_no,mode,instructions,response_policy,guard_policy,autonomy_policy,stages,reviewers,default_completion_criteria,default_acceptance_mode,roundtable,create_by,update_by)
select ?,?,?,?,?,jsonb_set(response_policy,'{leaderDefaultForHumanEnabled}',to_jsonb(cast(? as boolean))),guard_policy,cast(? as jsonb),cast(? as jsonb),cast(? as jsonb),?,?,cast(? as jsonb),?,?
from def_collab_definition_version where id=? and is_delete=0
""",
              IdGenerator.nextId(),
              id,
              expected + 1,
              mode.name(),
              input.instructions(),
              mode != CollabMode.DIRECT && mode != CollabMode.ROUNDTABLE,
              json.writeValueAsString(prepared.policy().autonomy()),
              json.writeValueAsString(input.stages()),
              json.writeValueAsString(input.reviewers()),
              prepared.policy().defaults().completionCriteria(),
              prepared.policy().defaults().acceptanceMode(),
              input.roundtable() == null ? null : json.writeValueAsString(input.roundtable()),
              actor,
              actor,
              current.versionId());
      if (inserted != 1) throw conflict();
    } catch (DuplicateKeyException e) {
      throw conflict();
    }
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "definition.publish",
            "DEFINITION",
            id,
            teamId,
            "version=" + (expected + 1),
            null,
            "WEB",
            null,
            "SUCCESS"));
    return definitions.getEffectiveDefinitionForTeam(teamId);
  }

  private BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "名称冲突或发布版本已变更");
  }

  @Override
  public List<Stage> stages(String id) {
    String data =
        db.queryForObject(
            "select stages::text from def_collab_definition_version where id=?", String.class, id);
    return List.of(json.readValue(data, Stage[].class));
  }

  @Override
  public List<String> reviewers(String id) {
    return db.queryForList(
        "select jsonb_array_elements_text(reviewers) from def_collab_definition_version where id=?",
        String.class,
        id);
  }

  private Map<String, List<String>> decodePolicy(String policy) {
    return AutonomyPolicy.merge(
        json.readValue(policy, new TypeReference<Map<String, List<String>>>() {}), null);
  }

  @Override
  public TaskPolicy taskPolicy(String id) {
    return db.queryForObject(
        "select autonomy_policy::text,default_completion_criteria,default_acceptance_mode from def_collab_definition_version where id=? and is_delete=0",
        (rs, n) ->
            new TaskPolicy(
                decodePolicy(rs.getString(1)), new TaskDefaults(rs.getString(2), rs.getString(3))),
        id);
  }

  @Override
  public Roundtable roundtable(String id) {
    return json.readValue(
        db.queryForObject(
            "select roundtable::text from def_collab_definition_version where id=? and mode='ROUNDTABLE' and is_delete=0",
            String.class,
            id),
        Roundtable.class);
  }

  public record Revision(
      String versionId,
      int versionNo,
      String instructions,
      List<Stage> stages,
      String mode,
      List<String> reviewers,
      Map<String, List<String>> autonomyPolicy,
      TaskDefaults taskDefaults,
      Roundtable roundtable) {}

  public List<Revision> history(String teamId, String actor) {
    if (org.findHumanMember(teamId, actor).filter(m -> "ACTIVE".equals(m.status())).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4030, "仅团队成员可查询版本");
    return db.query(
"""
select v.id,v.version_no,v.instructions,v.stages::text,v.mode,v.reviewers::text,v.autonomy_policy::text,v.default_completion_criteria,v.default_acceptance_mode,v.roundtable::text
from def_collab_definition_version v join def_collab_definition d on d.id=v.definition_id
where d.team_id=? and v.is_delete=0 order by v.version_no desc
""",
        (rs, n) ->
            new Revision(
                rs.getString(1),
                rs.getInt(2),
                rs.getString(3),
                List.of(json.readValue(rs.getString(4), Stage[].class)),
                rs.getString(5),
                List.of(json.readValue(rs.getString(6), String[].class)),
                decodePolicy(rs.getString(7)),
                new TaskDefaults(rs.getString(8), rs.getString(9)),
                rs.getString(10) == null
                    ? null
                    : json.readValue(rs.getString(10), Roundtable.class)),
        teamId);
  }
}
