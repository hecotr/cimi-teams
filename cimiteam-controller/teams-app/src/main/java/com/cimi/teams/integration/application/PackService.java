package com.cimi.teams.integration.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.DecideTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.TodoCreatedEvent;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.integration.api.ReworkReader;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.TaskDeliverySubmitted;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.workspace.api.ArtifactPublishedEvent;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class PackService implements ReworkReader {
  private final com.cimi.teams.definition.api.DefinitionFacade definitions;
  private final ObjectMapper json;
  private final ImFacade im;
  private final ApprovalFacade approvals;
  private final JdbcTemplate db;
  private final ProjectFacade projects;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final SessionFacade sessions;
  private final WorkspaceFacade workspace;

  public PackService(
      com.cimi.teams.definition.api.DefinitionFacade definitions,
      ObjectMapper json,
      ImFacade im,
      ApprovalFacade approvals,
      JdbcTemplate db,
      ProjectFacade projects,
      OrgFacade org,
      TaskFacade tasks,
      SessionFacade sessions,
      WorkspaceFacade workspace) {
    this.definitions = definitions;
    this.json = json;
    this.im = im;
    this.approvals = approvals;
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

  public record Link(
      String id,
      String taskId,
      String sessionId,
      String definitionVersionId,
      String teamVersionId) {}

  public record Decision(
      String decisionId,
      String versionId,
      Boolean accepted,
      String reason,
      List<String> affectedVersionIds) {
    public Decision(String decisionId, String versionId, Boolean accepted, String reason) {
      this(decisionId, versionId, accepted, reason, List.of());
    }

    public Decision {
      var ids = new java.util.TreeSet<String>();
      if (affectedVersionIds != null)
        for (String id : affectedVersionIds) {
          required(id, 64);
          ids.add(id);
        }
      if (Boolean.FALSE.equals(accepted) && versionId != null) ids.add(versionId);
      affectedVersionIds = List.copyOf(ids);
    }
  }

  public record ReworkPlan(
      String sourceLinkId, List<String> affectedVersionIds, List<String> reusedVerificationIds) {}

  public record Result(String reworkId, long sequence) {}

  public record Event(long sequence, String kind, String refId) {}

  private record Stored(
      Request request,
      Link link,
      Decision decision,
      Result result,
      List<String> submitted,
      ReworkPlan plan) {}

  private static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "委托或决定冲突，或尚未完成指定版本的内部验收");
  }

  private static void required(String field, int max) {
    if (field == null || field.isBlank() || field.length() > max)
      throw new BizException(CommonErrorCode.COMMON_4000, "请检查委托字段");
  }

  private String authorize(Request request, String actor) {
    var team = org.requireActiveTeam(request.teamId());
    var project = projects.requireActiveProject(team.projectId());
    if (!request.packProject().equals(project.externalRef())
        || !projects.hasProjectAdminRole(project.id(), actor))
      throw new BizException(CommonErrorCode.COMMON_4030, "项目映射或成员权限不满足");
    return org.findHumanMember(team.id(), actor)
        .filter(m -> "ACTIVE".equals(m.status()))
        .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030, "团队成员权限不满足"))
        .id();
  }

  public record Team(String id, String name, String teamVersionId) {}

  private record Access(String teamVersion, String definitionVersion) {}

  private Optional<Access> access(String project, String team, boolean lock) {
    return db
        .query(
            "select team_version_id,definition_version_id from int_pack_team_access where team_id=? and pack_project=? and enabled and is_delete=0"
                + (lock ? " for share" : ""),
            (rs, n) -> new Access(rs.getString(1), rs.getString(2)),
            team,
            project)
        .stream()
        .findFirst()
        .filter(
            a ->
                org.matchesConfirmedVersion(team, a.teamVersion())
                    && a.definitionVersion()
                        .equals(definitions.getEffectiveDefinitionForTeam(team).versionId()));
  }

  @Transactional
  public Team enable(String project, String team, String version, String actor) {
    required(project, 128);
    required(version, 64);
    authorize(new Request(project, null, null, team, null), actor);
    if (!org.matchesConfirmedVersion(team, version))
      throw new BizException(CommonErrorCode.COMMON_4091, "请先确认当前团队配置版本");
    var definition = definitions.getEffectiveDefinitionForTeam(team);
    db.update(
        """
      insert into int_pack_team_access(id,team_id,pack_project,team_version_id,definition_version_id,enabled,create_by,update_by)
      values(?,?,?,?,?,true,?,?) on conflict(team_id,pack_project) do update set enabled=true,
      team_version_id=excluded.team_version_id,definition_version_id=excluded.definition_version_id,
      update_by=excluded.update_by,update_time=now()
      """,
        IdGenerator.nextId(),
        team,
        project,
        version,
        definition.versionId(),
        actor,
        actor);
    return new Team(team, org.requireActiveTeam(team).name(), version);
  }

  public boolean disable(String project, String team, String actor) {
    required(project, 128);
    var t = org.findTeamById(team).orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
    if (!projects.hasProjectAdminRole(t.projectId(), actor)
        || projects.findById(t.projectId()).filter(p -> project.equals(p.externalRef())).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4030);
    return db.update(
            "update int_pack_team_access set enabled=false,update_by=?,update_time=now() where team_id=? and pack_project=? and enabled",
            actor,
            team,
            project)
        > 0;
  }

  public List<Team> teams(String packProject, String actor) {
    required(packProject, 128);
    return org.activeTeamIds(actor).stream()
        .flatMap(id -> org.findTeamById(id).stream())
        .filter(t -> "ACTIVE".equals(t.status()))
        .filter(
            t ->
                projects
                    .findById(t.projectId())
                    .filter(
                        p ->
                            "ACTIVE".equals(p.status())
                                && packProject.equals(p.externalRef())
                                && projects.hasProjectAdminRole(p.id(), actor))
                    .isPresent())
        .flatMap(
            t ->
                access(packProject, t.id(), false)
                    .map(a -> new Team(t.id(), t.name(), a.teamVersion()))
                    .stream())
        .toList();
  }

  public record Message(String clientMsgId, String text) {}

  public MessageDto send(String id, Message input, String actor) {
    var saved = load(id, false);
    String member = authorize(saved.request(), actor);
    required(input.clientMsgId(), 64);
    if (input.text() == null) throw new BizException(CommonErrorCode.COMMON_4000, "消息正文不能为空");
    var task =
        tasks
            .findTaskById(saved.link().taskId())
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
    return im.sendMessage(
        new SendMessageCommand(
            task.conversationId(),
            input.clientMsgId(),
            member,
            "HUMAN",
            "TEXT",
            "NORMAL",
            Map.of("text", input.text()),
            input.text(),
            List.of(),
            null,
            Map.of(),
            "USER",
            actor,
            0,
            null,
            null,
            null,
            false));
  }

  public record TodoDecision(
      String decision,
      String comment,
      String reworkTarget,
      Integer expectedVersion,
      boolean rememberInSession,
      String patternHint) {}

  public HumanTodoDto decideTodo(String id, String todoId, TodoDecision input, String actor) {
    var saved = load(id, false);
    authorize(saved.request(), actor);
    approvals
        .findTodoById(todoId)
        .filter(
            t ->
                saved.request().teamId().equals(t.teamId())
                    && saved.link().taskId().equals(t.taskId())
                    && (t.teamSessionId() == null
                        || saved.link().sessionId().equals(t.teamSessionId())))
        .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "委托待办不存在"));
    return approvals.decideTodo(
        new DecideTodoCommand(
            todoId,
            actor,
            input.decision(),
            input.comment(),
            input.reworkTarget(),
            "PACK",
            input.expectedVersion(),
            input.rememberInSession(),
            input.patternHint()));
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
    var access =
        access(input.packProject(), input.teamId(), true)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030, "项目未启用当前团队版本"));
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
    if (!access.definitionVersion().equals(session.collabDefinitionVersionId())) throw conflict();
    db.update(
        "update int_pack_delegation set team_version_id=?,task_id=?,session_id=?,definition_version_id=? where id=?",
        access.teamVersion(),
        task.id(),
        session.id(),
        session.collabDefinitionVersionId(),
        id);
    append(task.id(), "ACCEPTED", task.id());
    return new Link(
        id, task.id(), session.id(), session.collabDefinitionVersionId(), access.teamVersion());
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
                        rs.getString("definition_version_id"),
                        rs.getString("team_version_id")),
                    new Decision(
                        rs.getString("decision_id"),
                        rs.getString("delivered_version"),
                        rs.getObject("accepted", Boolean.class),
                        rs.getString("reason"),
                        List.of(json.readValue(rs.getString("affected_versions"), String[].class))),
                    new Result(rs.getString("rework_id"), rs.getLong("sequence")),
                    rs.getString("submitted_versions") == null
                        ? null
                        : List.of(
                            json.readValue(rs.getString("submitted_versions"), String[].class)),
                    rs.getString("rework_plan") == null
                        ? null
                        : json.readValue(rs.getString("rework_plan"), ReworkPlan.class)),
            id);
    if (rows.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4040, "委托不存在");
    return rows.get(0);
  }

  @EventListener
  public void submitted(TaskDeliverySubmitted event) {
    // Only versions published through this delegation can be part of its delivery.
    db.update(
        """
 update int_pack_delegation d set submitted_versions=(
 select coalesce(jsonb_agg(distinct e.ref_id),'[]'::jsonb)
 from int_pack_event e where e.link_id=d.id and e.kind='ARTIFACT_PUBLISHED'
 and e.is_delete=0 and e.ref_id in (select jsonb_array_elements_text(?::jsonb))
 ),update_by='system',update_time=now()
 where d.task_id=? and d.decision_id is null and d.is_delete=0
 """,
        json.writeValueAsString(event.artifactVersionIds()),
        event.taskId());
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Plan> forTask(String teamId, String taskId) {
    var plans =
        db.query(
            """
      select child.rework_plan from int_pack_delegation child
      join int_pack_delegation source on source.rework_id=child.id
        and source.id=child.rework_plan->>'sourceLinkId'
        and source.team_id=child.team_id and source.pack_project=child.pack_project
      where child.team_id=? and child.task_id=? and child.rework_plan is not null
        and child.is_delete=0 and source.is_delete=0 and source.accepted=false
      """,
            (rs, n) -> json.readValue(rs.getString(1), ReworkPlan.class),
            teamId,
            taskId);
    if (plans.isEmpty()) return Optional.empty();
    var plan = plans.get(0);
    var source = load(plan.sourceLinkId(), false);
    var original = new HashSet<>(plan.reusedVerificationIds());
    var current =
        eligibleVerifications(source, source.decision()).stream()
            .filter(v -> original.contains(v.id()))
            .toList();
    return Optional.of(new Plan(plan.sourceLinkId(), plan.affectedVersionIds(), current));
  }

  private ReworkPlan reworkPlan(Stored saved, Decision decision) {
    return new ReworkPlan(
        saved.link().id(),
        decision.affectedVersionIds(),
        eligibleVerifications(saved, decision).stream().map(Verification::id).toList());
  }

  private List<Verification> eligibleVerifications(Stored saved, Decision decision) {
    var affected = decision.affectedVersionIds();
    var eligible = new HashSet<String>();
    if (saved.submitted() != null)
      for (String id : saved.submitted()) {
        if (!affected.contains(id)
            && workspace
                .getArtifactVersion(id)
                .filter(v -> "ACCEPTED".equals(v.status()))
                .isPresent()) eligible.add(id);
      }
    // ApprovalFacade returns newest rounds first. A later failed or open round supersedes a pass.
    var seen = new HashSet<String>();
    var reused = new java.util.ArrayList<Verification>();
    if (!eligible.isEmpty())
      for (var record : approvals.listAcceptanceRecords(saved.link().taskId())) {
        if (!"VERIFICATION".equals(record.purpose())
            || !saved.request().teamId().equals(record.teamId())
            || record.inputHash() == null
            || !seen.add(record.inputHash())) continue;
        if ("PASSED".equals(record.status())
            && !record.artifactVersionIds().isEmpty()
            && eligible.containsAll(record.artifactVersionIds()))
          reused.add(new Verification(record.id(), List.copyOf(record.artifactVersionIds())));
      }
    return reused;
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
    if (decision.accepted() && !decision.affectedVersionIds().isEmpty()) throw conflict();
    if (saved.submitted() != null) {
      if (!saved.submitted().contains(decision.versionId())
          || !saved.submitted().containsAll(decision.affectedVersionIds())) throw conflict();
    } else if (decision.affectedVersionIds().size() > 1) throw conflict();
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
      db.update(
          "update int_pack_delegation set rework_plan=?::jsonb where id=?",
          json.writeValueAsString(reworkPlan(saved, decision)),
          rework);
    }
    long sequence =
        append(task, decision.accepted() ? "APPROVED" : "REJECTED", decision.versionId());
    try {
      db.update(
"""
update int_pack_delegation set decision_id=?,delivered_version=?,accepted=?,reason=?,rework_id=?,affected_versions=?::jsonb,update_by=?,update_time=now() where id=?
""",
          decision.decisionId(),
          decision.versionId(),
          decision.accepted(),
          decision.reason(),
          rework,
          json.writeValueAsString(decision.affectedVersionIds()),
          actor,
          id);
    } catch (org.springframework.dao.DuplicateKeyException e) {
      throw conflict();
    }

    return new Result(rework, sequence);
  }

  public record Status(
      Link link,
      String taskStatus,
      int taskVersion,
      Decision decision,
      Result result,
      String taskUrl,
      List<String> artifactVersionIds,
      List<String> submittedVersionIds,
      ReworkPlan reworkPlan) {}

  public Status status(String id, String actor) {
    var saved = load(id, false);
    authorize(saved.request(), actor);
    var task = tasks.findTaskById(saved.link().taskId()).orElseThrow();
    return new Status(
        saved.link(),
        task.status(),
        task.version(),
        saved.decision().decisionId() == null ? null : saved.decision(),
        saved.result(),
        "/api/v1/tasks/" + task.id(),
        db.queryForList(
            "select ref_id from int_pack_event where link_id=? and kind='ARTIFACT_PUBLISHED' and is_delete=0 order by seq",
            String.class,
            id),
        saved.submitted(),
        saved.plan());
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
    if ("READY".equals(event.toStatus())
        && ("COMPLETED".equals(event.fromStatus()) || "CANCELLED".equals(event.fromStatus()))
        && Boolean.TRUE.equals(
            db.queryForObject(
                "select exists(select 1 from int_pack_delegation where task_id=? and is_delete=0)",
                Boolean.class,
                event.taskId())))
      throw new BizException(CommonErrorCode.COMMON_4091, "Pack 原委托终态不可重开，请另建委托");
    if (event.taskId().equals(event.rootId()))
      append(event.taskId(), event.toStatus(), event.taskId());
  }

  @EventListener
  public void todo(TodoCreatedEvent event) {
    append(event.taskId(), "TODO", event.todoId());
  }
}
