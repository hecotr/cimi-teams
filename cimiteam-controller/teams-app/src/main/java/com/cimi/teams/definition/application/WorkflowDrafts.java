package com.cimi.teams.definition.application;

import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.application.WorkflowPublisher.Publish;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class WorkflowDrafts {
  public record Draft(String revision, Publish input) {}

  private final WorkflowPublisher publisher;
  private final DefinitionFacade definitions;
  private final JdbcTemplate db;
  private final ObjectMapper json;

  public WorkflowDrafts(
      WorkflowPublisher publisher,
      DefinitionFacade definitions,
      JdbcTemplate db,
      ObjectMapper json) {
    this.publisher = publisher;
    this.definitions = definitions;
    this.db = db;
    this.json = json;
  }

  public Draft read(String team, String actor) {
    publisher.requireOwner(team, actor);
    return db
        .query(
            "select revision,payload::text from def_workflow_draft where team_id=? and is_delete=0",
            (rs, n) -> new Draft(rs.getString(1), json.readValue(rs.getString(2), Publish.class)),
            team)
        .stream()
        .findFirst()
        .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "草稿不存在"));
  }

  public Draft save(String team, String revision, Publish input, String actor) {
    publisher.requireOwner(team, actor);
    if (input == null) throw new BizException(CommonErrorCode.COMMON_4000, "草稿不能为空");
    String next = IdGenerator.nextId();
    String payload = json.writeValueAsString(input);
    int changed =
        revision == null
            ? db.update(
                """
       insert into def_workflow_draft(id,team_id,revision,payload,create_by,update_by)
       values(?,?,?,cast(? as jsonb),?,?) on conflict do nothing
       """,
                IdGenerator.nextId(),
                team,
                next,
                payload,
                actor,
                actor)
            : db.update(
                """
       update def_workflow_draft set revision=?,payload=cast(? as jsonb),update_by=?,update_time=now()
       where team_id=? and revision=? and is_delete=0
       """,
                next,
                payload,
                actor,
                team,
                revision);
    if (changed != 1) throw conflict();
    return new Draft(next, input);
  }

  public Draft copy(String team, String versionId, String actor) {
    publisher.requireOwner(team, actor);
    var current = definitions.getEffectiveDefinitionForTeam(team);
    var source =
        publisher.history(team, actor).stream()
            .filter(v -> v.versionId().equals(versionId))
            .findFirst()
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "团队版本不存在"));
    return save(
        team,
        null,
        new Publish(
            current.name(),
            current.versionNo(),
            source.instructions(),
            source.stages(),
            source.mode(),
            source.reviewers(),
            source.autonomyPolicy(),
            source.taskDefaults(),
            source.roundtable()),
        actor);
  }

  public void delete(String team, String revision, String actor) {
    publisher.requireOwner(team, actor);
    if (db.update(
            "update def_workflow_draft set is_delete=1,update_by=?,update_time=now() where team_id=? and revision=? and is_delete=0",
            actor,
            team,
            revision)
        != 1) throw conflict();
  }

  @Transactional(rollbackFor = Exception.class)
  public CollabDefinitionDto publish(String team, String revision, String actor) {
    var draft = read(team, actor);
    if (!draft.revision().equals(revision)) throw conflict();
    delete(team, revision, actor);
    return publisher.publish(team, draft.input(), actor);
  }

  private BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "草稿已变更，请重新读取");
  }
}
