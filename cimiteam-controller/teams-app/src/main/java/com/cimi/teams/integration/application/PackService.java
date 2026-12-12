package com.cimi.teams.integration.application;

import com.cimi.teams.approval.api.TodoCreatedEvent;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.workspace.api.ArtifactPublishedEvent;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.List;
import java.util.Objects;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PackService {
  private final JdbcTemplate db;
  private final ProjectFacade projects;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final SessionFacade sessions;
  private final WorkspaceFacade workspace;

  public PackService(
      JdbcTemplate db,
      ProjectFacade projects,
      OrgFacade org,
      TaskFacade tasks,
      SessionFacade sessions,
      WorkspaceFacade workspace) {
    this.db = db;
    this.projects = projects;
    this.org = org;
    this.tasks = tasks;
    this.sessions = sessions;
    this.workspace = workspace;
  }

  public record Request(
      String packProject,
      String businessTaskId,
      String delegationId,
      String teamId,
      String title) {}

  public record Link(String id, String taskId, String sessionId, String definitionVersionId) {}

  public record Decision(String decisionId, String versionId, Boolean accepted, String reason) {}

  public record Result(String reworkId, long sequence) {}

  public record Event(long sequence, String kind, String refId) {}

  private record Stored(Request request, Link link, Decision decision, Result result) {}

  private static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "委托或决定冲突，或尚未完成指定版本的内部验收");
  }

  private static void required(String field, int max) {
    if (field == null || field.isBlank() || field.length() > max)
      throw new BizException(CommonErrorCode.COMMON_4000, "请检查委托字段");
  }

  private void authorize(Request request, String actor) {
    var team = org.requireActiveTeam(request.teamId());
    var project = projects.requireActiveProject(team.projectId());
    if (!request.packProject().equals(project.externalRef())
        || !projects.hasProjectAdminRole(project.id(), actor)
        || org.findHumanMember(team.id(), actor).filter(m -> "ACTIVE".equals(m.status())).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4030, "项目映射或成员权限不满足");
  }

  @Transactional(rollbackFor = Exception.class)
  public Link delegate(Request input, String actor) {
    required(input.packProject(), 128);
    required(input.delegationId(), 128);
    required(input.businessTaskId(), 128);
    required(input.teamId(), 64);
    required(input.title(), 256);
    authorize(input, actor);
    return create(input, actor, null);
  }

  private Link create(Request input, String actor, String reason) {
    String id = IdGenerator.nextId();
    int rows =
        db.update(
"""
insert into int_pack_delegation(id,pack_project,business_task,delegation_id,team_id,title,create_by,update_by)
values(?,?,?,?,?,?,?,?) on conflict(pack_project,delegation_id) do nothing
""",
            id,
            input.packProject(),
            input.businessTaskId(),
            input.delegationId(),
            input.teamId(),
            input.title(),
            actor,
            actor);
    if (rows == 0) {
      String existing =
          db.queryForObject(
              "select id from int_pack_delegation where pack_project=? and delegation_id=?",
              String.class,
              input.packProject(),
              input.delegationId());
      var saved = load(existing, false);
      if (!input.equals(saved.request()) || reason != null) throw conflict();
      return saved.link();
    }
    var task =
        tasks.createTask(
            new CreateTaskCommand(
                input.teamId(),
                null,
                input.title(),
                reason,
                null,
                null,
                null,
                null,
                "SELF",
                "HIGH",
                null,
                true,
                actor));
    var session =
        sessions.ensureTeamSession(input.teamId(), "TASK", task.conversationId(), task.id());
    db.update(
        "update int_pack_delegation set task_id=?,session_id=?,definition_version_id=? where id=?",
        task.id(),
        session.id(),
        session.collabDefinitionVersionId(),
        id);
    append(task.id(), "ACCEPTED", task.id());
    return new Link(id, task.id(), session.id(), session.collabDefinitionVersionId());
  }

  private Stored load(String id, boolean lock) {
    var rows =
        db.query(
            "select * from int_pack_delegation where id=? and is_delete=0"
                + (lock ? " for update" : ""),
            (rs, n) ->
                new Stored(
                    new Request(
                        rs.getString("pack_project"),
                        rs.getString("business_task"),
                        rs.getString("delegation_id"),
                        rs.getString("team_id"),
                        rs.getString("title")),
                    new Link(
                        id,
                        rs.getString("task_id"),
                        rs.getString("session_id"),
                        rs.getString("definition_version_id")),
                    new Decision(
                        rs.getString("decision_id"),
                        rs.getString("delivered_version"),
                        rs.getObject("accepted", Boolean.class),
                        rs.getString("reason")),
                    new Result(rs.getString("rework_id"), rs.getLong("sequence"))),
            id);
    if (rows.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4040, "委托不存在");
    return rows.get(0);
  }

  @Transactional(rollbackFor = Exception.class)
  public Result decide(String id, Decision decision, String actor) {
    required(decision.decisionId(), 128);
    required(decision.versionId(), 64);
    if (decision.accepted() == null) throw new BizException(CommonErrorCode.COMMON_4000, "缺少业务决定");
    if (!decision.accepted()) required(decision.reason(), 2048);
    var saved = load(id, true);
    var input = saved.request();
    authorize(input, actor);
    if (saved.decision().decisionId() != null) {
      if (!Objects.equals(saved.decision(), decision)) throw conflict();
      return saved.result();
    }
    String task = saved.link().taskId();
    if (tasks.findTaskById(task).filter(t -> "COMPLETED".equals(t.status())).isEmpty()
        || !Boolean.TRUE.equals(
            db.queryForObject(
                "select exists(select 1 from int_pack_event where link_id=? and kind='ARTIFACT_PUBLISHED' and ref_id=?)",
                Boolean.class,
                id,
                decision.versionId()))
        || workspace
            .getArtifactVersion(decision.versionId())
            .filter(v -> "ACCEPTED".equals(v.status()))
            .isEmpty()) throw conflict();
    String rework = null;
    if (!decision.accepted()) {
      rework =
          create(
                  new Request(
                      input.packProject(),
                      input.businessTaskId(),
                      "rework-" + IdGenerator.nextId(),
                      input.teamId(),
                      input.title()),
                  actor,
                  decision.reason())
              .id();
    }
    long sequence =
        append(task, decision.accepted() ? "APPROVED" : "REJECTED", decision.versionId());
    try {
      db.update(
"""
update int_pack_delegation set decision_id=?,delivered_version=?,accepted=?,reason=?,rework_id=?,update_by=?,update_time=now() where id=?
""",
          decision.decisionId(),
          decision.versionId(),
          decision.accepted(),
          decision.reason(),
          rework,
          actor,
          id);
    } catch (org.springframework.dao.DuplicateKeyException e) {
      throw conflict();
    }

    return new Result(rework, sequence);
  }

  public record Status(
      Link link, String taskStatus, int taskVersion, Decision decision, Result result) {}

  public Status status(String id, String actor) {
    var saved = load(id, false);
    authorize(saved.request(), actor);
    var task = tasks.findTaskById(saved.link().taskId()).orElseThrow();
    return new Status(
        saved.link(),
        task.status(),
        task.version(),
        saved.decision().decisionId() == null ? null : saved.decision(),
        saved.result());
  }

  public enum Control {
    PAUSE,
    RESUME,
    CANCEL
  }

  @Transactional(rollbackFor = Exception.class)
  public Status control(String id, Control command, String reason, int version, String actor) {
    var saved = load(id, false);
    authorize(saved.request(), actor);
    String task = saved.link().taskId();
    switch (command) {
      case PAUSE -> tasks.pauseTask(task, reason, version, actor);
      case RESUME -> tasks.resumeTask(task, version, actor);
      case CANCEL -> tasks.cancelTask(task, reason, version, actor);
    }
    return status(id, actor);
  }

  public List<Event> events(String id, long after, String actor) {
    authorize(load(id, false).request(), actor);
    return db.query(
        "select seq,kind,ref_id from int_pack_event where link_id=? and seq>? order by seq limit 100",
        (rs, n) -> new Event(rs.getLong(1), rs.getString(2), rs.getString(3)),
        id,
        after);
  }

  private long append(String task, String kind, String ref) {
    if (task == null) return 0;
    var rows =
        db.query(
"""
update int_pack_delegation set sequence=sequence+1,update_time=now() where task_id=? and decision_id is null returning id,sequence
""",
            (rs, n) -> new Position(rs.getString(1), rs.getLong(2)),
            task);
    if (rows.isEmpty()) return 0;
    var pos = rows.get(0);
    db.update(
        "insert into int_pack_event(id,link_id,seq,kind,ref_id,create_by,update_by) values(?,?,?,?,?,'system','system')",
        IdGenerator.nextId(),
        pos.id(),
        pos.seq(),
        kind,
        ref);
    return pos.seq();
  }

  private record Position(String id, long seq) {}

  @EventListener
  public void artifact(ArtifactPublishedEvent event) {
    append(event.rootTaskId(), "ARTIFACT_PUBLISHED", event.artifactVersionId());
  }

  @EventListener
  public void status(TaskStatusChangedEvent event) {
    if (event.taskId().equals(event.rootId()))
      append(event.taskId(), event.toStatus(), event.taskId());
  }

  @EventListener
  public void todo(TodoCreatedEvent event) {
    append(event.taskId(), "TODO", event.todoId());
  }
}
