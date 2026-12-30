package com.cimi.teams.grant.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.grant.api.ResourceAccess;
import com.cimi.teams.grant.api.ResourceAccessRemoved;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.TaskFacade;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class ResourceGrants implements ResourceAccess {
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final ApprovalFacade approvals;
  private final AuditFacade audit;
  private final ApplicationEventPublisher events;
  private final ObjectMapper json;

  public ResourceGrants(
      JdbcTemplate db,
      OrgFacade org,
      TaskFacade tasks,
      ApprovalFacade approvals,
      AuditFacade audit,
      ApplicationEventPublisher events,
      ObjectMapper json) {
    this.db = db;
    this.org = org;
    this.tasks = tasks;
    this.approvals = approvals;
    this.audit = audit;
    this.events = events;
    this.json = json;
  }

  public record Input(String kind, String resource, String operation, Boolean approvalRequired) {}

  public record Grant(
      String id, String kind, String resource, String operation, boolean approvalRequired) {}

  public record Scope(int version, List<String> grantIds) {}

  private BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "无资源授权操作权限");
  }

  private void owner(String team, String actor) {
    if (!org.requireActiveTeam(team).ownerUserId().equals(actor)) throw denied();
  }

  private void lock(String team) {
    db.queryForObject(
        "select 1 from pg_advisory_xact_lock(hashtextextended(?,0))",
        Integer.class,
        "RESOURCE:" + team);
  }

  private void validate(String kind, String resource, String operation) {
    if (kind == null
        || !Set.of("REPOSITORY", "KNOWLEDGE_BASE", "CONNECTOR").contains(kind)
        || resource == null
        || resource.isBlank()
        || resource.length() > 128
        || !resource.equals(resource.strip())
        || operation == null
        || !operation.matches("[a-z][a-z0-9_.:-]{0,63}"))
      throw new BizException(CommonErrorCode.COMMON_4000, "资源类型、资源标识或操作无效");
  }

  @Transactional(rollbackFor = Exception.class)
  public String grant(String team, Input input, String actor) {
    owner(team, actor);
    validate(input.kind(), input.resource(), input.operation());
    if (input.approvalRequired() == null)
      throw new BizException(CommonErrorCode.COMMON_4000, "需要指定审批方式");
    lock(team);
    String id = IdGenerator.nextId();
    if (db.update(
            """
       insert into gr_team_resource(id,team_id,kind,resource,operation,approval_required,create_by,update_by)
       values(?,?,?,?,?,?,?,?) on conflict do nothing
       """,
            id,
            team,
            input.kind(),
            input.resource(),
            input.operation(),
            input.approvalRequired(),
            actor,
            actor)
        != 1) throw new BizException(CommonErrorCode.COMMON_4090, "资源操作已授权");
    changed(team, actor, "grant.resource", id);
    return id;
  }

  private List<String> path(String team, String task) {
    var ids = new ArrayList<String>();
    while (task != null) {
      if (ids.contains(task)) throw denied();
      var row =
          tasks
              .findTaskById(task)
              .filter(
                  t ->
                      team.equals(t.teamId())
                          && !t.archived()
                          && !t.paused()
                          && !Set.of("PAUSED", "FAILED", "CANCELLED", "COMPLETED", "ARCHIVED")
                              .contains(t.status()))
              .orElseThrow(this::denied);
      ids.add(row.id());
      task = row.parentId();
    }
    return ids;
  }

  private List<Grant> effective(String team, List<String> path) {
    return db.query(
        """
      select g.id,g.kind,g.resource,g.operation,g.approval_required from gr_team_resource g
      where g.team_id=? and g.is_delete=0 and not exists(
        select 1 from gr_task_scope s where s.team_id=g.team_id and s.is_delete=0
        and jsonb_exists(cast(? as jsonb),s.task_id) and not jsonb_exists(s.grant_ids,g.id))
      order by g.kind,g.resource,g.operation
      """,
        (rs, n) ->
            new Grant(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getBoolean(5)),
        team,
        json.writeValueAsString(path));
  }

  public List<Grant> list(String team, String task, String member, String actor) {
    owner(team, actor);
    if (member != null && !active(team, member)) throw denied();
    var grants = effective(team, path(team, task));
    if (member == null) return grants;
    return grants.stream()
        .filter(
            g ->
                !g.approvalRequired()
                    || (task != null
                        && "ALLOWED".equals(approval(g, task, member, team, false).status())))
        .toList();
  }

  public List<String> members(String team, String grantId, String task, String actor) {
    owner(team, actor);
    var grant =
        effective(team, path(team, task)).stream().filter(g -> g.id().equals(grantId)).findFirst();
    if (grant.isEmpty()) return List.of();
    return org.listActiveMembers(team).stream()
        .filter(m -> "AGENT".equals(m.memberType()) && !"OBSERVER".equals(m.teamRole()))
        .map(m -> m.id())
        .filter(
            id ->
                !grant.get().approvalRequired()
                    || (task != null
                        && "ALLOWED".equals(approval(grant.get(), task, id, team, false).status())))
        .sorted()
        .toList();
  }

  public Scope scope(String team, String task, String actor) {
    owner(team, actor);
    path(team, task);
    return db
        .query(
            "select version,grant_ids::text from gr_task_scope where team_id=? and task_id=? and is_delete=0",
            (rs, n) ->
                new Scope(rs.getInt(1), List.of(json.readValue(rs.getString(2), String[].class))),
            team,
            task)
        .stream()
        .findFirst()
        .orElse(new Scope(0, null));
  }

  @Transactional(rollbackFor = Exception.class)
  public void narrow(String team, String task, List<String> ids, Integer expected, String actor) {
    owner(team, actor);
    if (ids == null || expected == null || ids.stream().distinct().count() != ids.size())
      throw new BizException(CommonErrorCode.COMMON_4000, "需要版本和不重复的授权列表");
    lock(team);
    var lineage = path(team, task);
    if (scope(team, task, actor).version() != expected)
      throw new BizException(CommonErrorCode.COMMON_4090, "授权范围已变更");
    var allowed = effective(team, lineage).stream().map(Grant::id).toList();
    if (!allowed.containsAll(ids)) throw denied();
    db.update(
        """
      insert into gr_task_scope(id,team_id,task_id,grant_ids,create_by,update_by) values(?,?,?,cast(? as jsonb),?,?)
      on conflict(task_id) do update set grant_ids=excluded.grant_ids,version=gr_task_scope.version+1,update_by=excluded.update_by,update_time=now()
      """,
        IdGenerator.nextId(),
        team,
        task,
        json.writeValueAsString(ids),
        actor,
        actor);
    for (String removed : allowed) if (!ids.contains(removed)) isolate(removed, task, actor);
    changed(team, actor, "grant.narrow", task);
  }

  @Transactional(rollbackFor = Exception.class)
  public void revoke(String team, String id, String actor) {
    owner(team, actor);
    removeResource(team, id, actor);
  }

  void removeResource(String team, String id, String actor) {
    lock(team);
    if (db.update(
            "update gr_team_resource set is_delete=1,update_by=?,update_time=now() where team_id=? and id=? and is_delete=0",
            actor,
            team,
            id)
        == 0) return;
    isolate(id, null, actor);
    changed(team, actor, "grant.revokeResource", id);
  }

  private void isolate(String grant, String task, String actor) {
    var requests =
        db.queryForList(
            """
        select todo_id from gr_resource_request where grant_id=? and is_delete=0
        and (cast(? as text) is null or jsonb_exists(lineage,?)) order by todo_id
        """,
            String.class,
            grant,
            task,
            task);
    for (String todo : requests) approvals.voidResourceRequest(todo, grant, actor);
    var sessions =
        db.queryForList(
            """
      select distinct member_session_id from gr_resource_use where grant_id=? and is_delete=0
      and (cast(? as text) is null or jsonb_exists(lineage,?)) order by member_session_id
      """,
            String.class,
            grant,
            task,
            task);
    for (String id : sessions) events.publishEvent(new ResourceAccessRemoved(id, actor));
  }

  private boolean active(String team, String member) {
    return org.findMemberById(team, member)
        .filter(
            m ->
                "ACTIVE".equals(m.status())
                    && "AGENT".equals(m.memberType())
                    && !"OBSERVER".equals(m.teamRole()))
        .isPresent();
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Decision check(
      Execution ctx, String kind, String resource, String operation, boolean request) {
    validate(kind, resource, operation);
    lock(ctx.team());
    org.requireActiveTeam(ctx.team());
    if (ctx.task() == null || !active(ctx.team(), ctx.member())) throw denied();
    var lineage = path(ctx.team(), ctx.task());
    var grant =
        effective(ctx.team(), lineage).stream()
            .filter(
                g ->
                    kind.equals(g.kind())
                        && resource.equals(g.resource())
                        && operation.equals(g.operation()))
            .findFirst();
    Decision decision =
        grant
            .map(g -> approval(g, ctx.task(), ctx.member(), ctx.team(), request))
            .orElse(new Decision("DENIED", null, null));
    boolean allowed = "ALLOWED".equals(decision.status());
    if (allowed)
      db.update(
          """
      insert into gr_resource_use(id,grant_id,activation_id,task_id,lineage,member_id,member_session_id,create_by,update_by)
      values(?,?,?,?,cast(? as jsonb),?,?,?,?) on conflict do nothing
      """,
          IdGenerator.nextId(),
          decision.grantId(),
          ctx.activation(),
          ctx.task(),
          json.writeValueAsString(lineage),
          ctx.member(),
          ctx.session(),
          ctx.member(),
          ctx.member());
    audit.record(
        new RecordAuditCommand(
            ctx.member(),
            "AGENT",
            null,
            "grant.check",
            "RESOURCE",
            decision.grantId(),
            ctx.team(),
            "activation="
                + ctx.activation()
                + ", task="
                + ctx.task()
                + ", operation="
                + operation
                + ", decision="
                + decision.status(),
            null,
            "MCP",
            null,
            allowed ? "SUCCESS" : "DENIED"));
    return decision;
  }

  private Decision approval(Grant grant, String task, String member, String team, boolean request) {
    if (!grant.approvalRequired()) return new Decision("ALLOWED", grant.id(), null);
    String owner = org.requireActiveTeam(team).ownerUserId();
    var prior =
        db.queryForList(
            "select todo_id from gr_resource_request where grant_id=? and task_id=? and member_id=? and is_delete=0",
            String.class,
            grant.id(),
            task,
            member);
    if (!prior.isEmpty()) {
      var todo = approvals.findTodoById(prior.get(0)).orElseThrow(this::denied);
      if ("OPEN".equals(todo.status())) return new Decision("PENDING", grant.id(), todo.id());
      if ("DECIDED".equals(todo.status())
          && "APPROVE".equals(todo.decision())
          && owner.equals(todo.decidedBy())) return new Decision("ALLOWED", grant.id(), todo.id());
      if ("DECIDED".equals(todo.status())) return new Decision("DENIED", grant.id(), todo.id());
    }
    if (!request) return new Decision("DENIED", grant.id(), null);
    var todo =
        approvals.createTodo(
            new CreateHumanTodoCommand(
                "GENERAL_APPROVAL",
                "审批资源操作：" + grant.operation() + " " + grant.resource(),
                json.writeValueAsString(grant),
                team,
                null,
                task,
                "RESOURCE_GRANT",
                grant.id(),
                null,
                member,
                null,
                owner,
                null,
                null,
                null,
                member));
    db.update(
        """
      insert into gr_resource_request(id,grant_id,task_id,member_id,todo_id,lineage,create_by,update_by) values(?,?,?,?,?,cast(? as jsonb),?,?)
      on conflict(grant_id,task_id,member_id) do update set todo_id=excluded.todo_id,lineage=excluded.lineage,update_time=now(),update_by=excluded.update_by
      """,
        IdGenerator.nextId(),
        grant.id(),
        task,
        member,
        todo.id(),
        json.writeValueAsString(path(team, task)),
        member,
        member);
    return new Decision("PENDING", grant.id(), todo.id());
  }

  private void changed(String team, String actor, String action, String id) {
    audit.record(
        new RecordAuditCommand(
            actor, "USER", null, action, "RESOURCE", id, team, null, null, "WEB", null, "SUCCESS"));
  }
}
