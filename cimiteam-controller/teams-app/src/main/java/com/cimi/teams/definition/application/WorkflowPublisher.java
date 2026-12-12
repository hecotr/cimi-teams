package com.cimi.teams.definition.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.Stage;
import com.cimi.teams.definition.api.StageExitPolicy;
import com.cimi.teams.definition.api.WorkflowVersions;
import com.cimi.teams.definition.domain.CollabMode;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
      List<String> reviewers) {
    public Publish(String name, Integer expectedVersion, String instructions, List<Stage> stages) {
      this(name, expectedVersion, instructions, stages, "STAGED", List.of());
    }

    public Publish {
      if (mode == null) mode = "STAGED";
      if (reviewers == null) reviewers = List.of();
    }
  }

  @Transactional(rollbackFor = Exception.class)
  public CollabDefinitionDto publish(String teamId, Publish input, String actor) {
    var team =
        org.findTeamById(teamId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "团队不存在"));
    if (!team.ownerUserId().equals(actor))
      throw new BizException(CommonErrorCode.COMMON_4030, "仅团队所有者可发布");
    CollabMode mode;
    try {
      mode = CollabMode.fromCode(input.mode());
    } catch (IllegalArgumentException e) {
      throw new BizException(CommonErrorCode.COMMON_4000, "无效协作模式");
    }
    if (mode == CollabMode.ROUNDTABLE)
      throw new BizException(CommonErrorCode.COMMON_4000, "圆桌需要参与者与轮次");
    var agents =
        org.listActiveMembers(teamId).stream()
            .filter(m -> "AGENT".equals(m.memberType()) && "ACTIVE".equals(m.status()))
            .map(m -> m.id())
            .toList();
    if (!agents.containsAll(input.reviewers())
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
    String id = current.builtin() ? IdGenerator.nextId() : current.definitionId();
    org.bindWorkflow(teamId, id, actor, team.version());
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
insert into def_collab_definition_version(id,definition_id,version_no,mode,instructions,response_policy,guard_policy,autonomy_policy,stages,reviewers,create_by,update_by)
select ?,?,?,?,?,jsonb_set(response_policy,'{leaderDefaultForHumanEnabled}',to_jsonb(cast(? as boolean))),guard_policy,autonomy_policy,cast(? as jsonb),cast(? as jsonb),?,?
from def_collab_definition_version where id=? and is_delete=0
""",
              IdGenerator.nextId(),
              id,
              expected + 1,
              mode.name(),
              input.instructions(),
              mode != CollabMode.DIRECT,
              json.writeValueAsString(input.stages()),
              json.writeValueAsString(input.reviewers()),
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

  public record Revision(
      String versionId,
      int versionNo,
      String instructions,
      List<Stage> stages,
      String mode,
      List<String> reviewers) {}

  public List<Revision> history(String teamId, String actor) {
    if (org.findHumanMember(teamId, actor).filter(m -> "ACTIVE".equals(m.status())).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4030, "仅团队成员可查询版本");
    return db.query(
"""
select v.id,v.version_no,v.instructions,v.stages::text,v.mode,v.reviewers::text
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
                List.of(json.readValue(rs.getString(6), String[].class))),
        teamId);
  }
}
