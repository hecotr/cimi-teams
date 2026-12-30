package com.cimi.teams.mailbox.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.mailbox.infrastructure.ActivationMapper;
import com.cimi.teams.mailbox.infrastructure.MailboxItemEntity;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import com.cimi.teams.task.api.TaskFacade;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * Serialize admission per project across all controllers and workers. No slot is held by a waiter.
 */
@Service
public class WorkspaceDispatch {
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final ProjectFacade projects;
  private final TaskFacade tasks;
  private final BudgetFacade budget;
  private final AuditFacade audit;
  private final ActivationMapper activations;
  private final ApprovalFacade approvals;
  private final GuardFacade guard;

  public WorkspaceDispatch(
      JdbcTemplate db,
      OrgFacade org,
      ProjectFacade projects,
      TaskFacade tasks,
      BudgetFacade budget,
      AuditFacade audit,
      ActivationMapper activations,
      ApprovalFacade approvals,
      GuardFacade guard) {
    this.db = db;
    this.org = org;
    this.projects = projects;
    this.tasks = tasks;
    this.budget = budget;
    this.audit = audit;
    this.activations = activations;
    this.approvals = approvals;
    this.guard = guard;
  }

  public record Limits(
      String period, Integer concurrency, Long turns, Long activeMs, Long tokens, int version) {
    void validate() {
      if (period == null
          || !Set.of("TOTAL", "DAY", "MONTH").contains(period)
          || version < 0
          || (concurrency != null && concurrency <= 0)
          || (turns != null && turns <= 0)
          || (activeMs != null && activeMs <= 0)
          || (tokens != null && tokens <= 0))
        throw new BizException(CommonErrorCode.COMMON_4000, "请选择统计周期，限额须为正整数或留空");
    }

    LocalDateTime start(LocalDateTime now) {
      return switch (period) {
        case "DAY" -> now.toLocalDate().atStartOfDay();
        case "MONTH" -> now.toLocalDate().withDayOfMonth(1).atStartOfDay();
        default -> LocalDateTime.of(1, 1, 1, 0, 0);
      };
    }

    String blocked(Usage u) {
      if (turns != null && turns - u.reserved() <= u.settled().turns()) return "WORKSPACE_TURNS";
      if (tokens != null && tokens <= u.settled().tokens()) return "WORKSPACE_TOKENS";
      if (activeMs != null && activeMs <= u.settled().activeMs()) return "WORKSPACE_TIME";
      if (concurrency != null && concurrency <= u.running()) return "WORKSPACE_CONCURRENCY";
      return null;
    }
  }

  public record Usage(long running, long reserved, BudgetFacade.Consumption settled) {}

  public record Waiting(
      String id, String teamId, String cause, int priority, LocalDateTime since, int version) {}

  public record Snapshot(
      Limits limits,
      Usage usage,
      String blocked,
      boolean canManage,
      long waiting,
      List<Waiting> queue,
      LocalDateTime checkedAt) {}

  private Limits limits(String project) {
    return db
        .query(
            "select period,concurrency,turns,active_ms,tokens,version from mb_dispatch_quota where id=? and is_delete=0",
            (rs, n) ->
                new Limits(
                    rs.getString(1),
                    rs.getObject(2, Integer.class),
                    rs.getObject(3, Long.class),
                    rs.getObject(4, Long.class),
                    rs.getObject(5, Long.class),
                    rs.getInt(6)),
            project)
        .stream()
        .findFirst()
        .orElse(new Limits("TOTAL", null, null, null, null, 0));
  }

  private void lock(String project) {
    // Deliberately a separate statement. READ COMMITTED must see the preceding winner's commit.
    db.queryForObject(
        "select 1 from pg_advisory_xact_lock(hashtextextended(?,72))", Integer.class, project);
  }

  private Usage usage(String project, Limits limits, LocalDateTime now) {
    var teams = org.projectTeamIds(project);
    var pending = teams.isEmpty() ? List.<String>of() : activations.inFlightIds(teams);
    long running = pending.size() - approvals.pendingPermissions(pending);
    return new Usage(running, pending.size(), budget.consumption(teams, limits.start(now)));
  }

  private void manage(String project, String actor) {
    if (!projects.hasProjectAdminRole(project, actor))
      throw new BizException(CommonErrorCode.COMMON_4030, "仅工作空间所有者和管理员可以管理调度");
    projects.requireActiveProject(project);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Snapshot read(String project, String actor) {
    if (!projects.isProjectMember(project, actor))
      throw new BizException(CommonErrorCode.COMMON_4030);
    boolean admin = projects.hasProjectAdminRole(project, actor);
    var now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
    var quota = limits(project);
    var usage = usage(project, quota, now);
    String waiting =
        " from mb_mailbox_item where status='READY' and queue_project_id=? and queue_reason is not null and is_delete=0";
    long count = db.queryForObject("select count(*)" + waiting, Long.class, project);
    // No message text, task title, private inputs or worker credentials in the queue.
    var queue =
        admin
            ? db.query(
                "select id,queue_team_id,queue_reason,priority,queued_at,version"
                    + waiting
                    + " order by priority,create_time,id limit 100",
                (rs, n) ->
                    new Waiting(
                        rs.getString(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getInt(4),
                        rs.getObject(5, LocalDateTime.class),
                        rs.getInt(6)),
                project)
            : List.<Waiting>of();
    return new Snapshot(quota, usage, quota.blocked(usage), admin, count, queue, now);
  }

  @Transactional
  public Limits save(String project, String actor, Limits input) {
    manage(project, actor);
    input.validate();
    lock(project);
    Limits old = limits(project);
    if (old.version() != input.version()) throw conflict();
    if (old.version() == 0) {
      db.update(
          "insert into mb_dispatch_quota(id,period,concurrency,turns,active_ms,tokens,create_by,update_by) values(?,?,?,?,?,?,?,?)",
          project,
          input.period(),
          input.concurrency(),
          input.turns(),
          input.activeMs(),
          input.tokens(),
          actor,
          actor);
    } else {
      if (db.update(
              "update mb_dispatch_quota set period=?,concurrency=?,turns=?,active_ms=?,tokens=?,update_by=?,update_time=now(),version=version+1 where id=? and version=?",
              input.period(),
              input.concurrency(),
              input.turns(),
              input.activeMs(),
              input.tokens(),
              actor,
              project,
              input.version())
          != 1) throw conflict();
    }
    var saved = limits(project);
    record(actor, project, "dispatch.configure", old + " → " + saved);
    return saved;
  }

  @Transactional
  public void cancel(String project, String item, int version, String actor) {
    manage(project, actor);
    if (db.update(
            """
      update mb_mailbox_item set status='CANCELLED',result_note='QUEUE_CANCELLED',update_by=?,update_time=now(),version=version+1
       where id=? and version=? and status='READY' and queue_project_id=? and queue_reason is not null and is_delete=0
      """,
            actor,
            item,
            version,
            project)
        != 1) throw conflict();
    record(actor, project, "dispatch.cancel", "取消排队 " + item);
  }

  private static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "配额或排队状态已变化，请刷新后核对");
  }

  private void record(String actor, String project, String action, String detail) {
    audit.record(
        new RecordAuditCommand(
            actor, "USER", null, action, "PROJECT", project, null, detail, null, "WEB", null,
            "SUCCESS"));
  }

  private String invalid(MailboxItemEntity item, String team, String root, LocalDateTime now) {
    String task = item.getTaskId();
    if (task == null || task.isBlank()) task = root;
    if (task == null || task.isBlank()) return null;
    if (root != null && !root.equals(task)) {
      String parent = taskGuard(root, team, null, now);
      if (parent != null) return parent;
    }
    return taskGuard(task, team, item, now);
  }

  private String taskGuard(String task, String team, MailboxItemEntity item, LocalDateTime now) {
    var row = tasks.findTaskById(task).orElse(null);
    if (row == null
        || !team.equals(row.teamId())
        || row.archived()
        || Set.of("COMPLETED", "CANCELLED", "ARCHIVED", "FAILED").contains(row.status()))
      return "TASK_CLOSED";
    if (item != null
        && "TASK_ASSIGNED".equals(item.getTriggerType())
        && !item.getTeamMemberId().equals(row.assigneeMemberId())) return "TASK_REASSIGNED";
    if (row.dueAt() != null && !row.dueAt().isAfter(now)) return "TASK_EXPIRED";
    if ("BLOCKED".equals(row.status()) || "BACKLOG".equals(row.status())) return "TASK_BLOCKED";
    if (row.paused() || "PAUSED".equals(row.status())) return "TASK_PAUSED";
    return null;
  }

  record Admission(List<MailboxItemEntity> items, boolean scanNext) {
    static final Admission WAIT = new Admission(List.of(), false);
    static final Admission SKIP_PAGE = new Admission(List.of(), true);
  }

  /** All items are locked. A downstream task cannot delay its own prerequisite. */
  Admission admit(
      String team,
      TeamSessionDto session,
      String root,
      List<MailboxItemEntity> items,
      LocalDateTime now) {
    var target =
        org.findTeamById(team).orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
    String project = target.projectId();
    lock(project);
    var member = org.findMemberById(team, items.get(0).getTeamMemberId()).orElse(null);
    if (!"ACTIVE".equals(target.status())
        || projects.findById(project).filter(p -> "ACTIVE".equals(p.status())).isEmpty()
        || member == null
        || !"ACTIVE".equals(member.status())
        || session == null
        || !"ACTIVE".equals(session.status())) {
      defer(items, project, team, "ACCESS_CHANGED", now);
      return Admission.WAIT;
    }
    var runnable = new ArrayList<MailboxItemEntity>();
    for (var item : items) {
      var reason = invalid(item, team, root, now);
      if (reason == null) runnable.add(item);
      else if ("TASK_PAUSED".equals(reason) || "TASK_BLOCKED".equals(reason))
        defer(List.of(item), project, team, reason, now);
      else
        db.update(
            "update mb_mailbox_item set status='CANCELLED',result_note=?,version=version+1,update_time=? where id=? and status='READY'",
            reason,
            now,
            item.getId());
    }
    if (runnable.isEmpty()) return Admission.SKIP_PAGE;
    var quota = limits(project);
    String reason = null;
    if (quota.version() > 0) reason = quota.blocked(usage(project, quota, now));
    if (reason == null && budget.schedulingBlocked(team, root)) reason = "TEAM_BUDGET";
    var head = runnable.get(0);
    if (reason == null && earlier(project, head, now)) reason = "QUEUE_ORDER";
    if (reason != null) {
      defer(runnable, project, team, reason, now);
      return Admission.WAIT;
    }
    // An activation has one task context. Keep consecutive messages of that task together.
    int end = 1;
    while (end < runnable.size()
        && Objects.equals(head.getTaskId(), runnable.get(end).getTaskId())
        && Boolean.TRUE.equals(head.getMergeable())
        && Boolean.TRUE.equals(runnable.get(end).getMergeable())) end++;
    if (end < runnable.size())
      defer(runnable.subList(end, runnable.size()), project, team, "QUEUE_ORDER", now);
    return new Admission(List.copyOf(runnable.subList(0, end)), false);
  }

  // A blocked team, a suspended session or a live lease must not monopolise a free slot.
  private boolean earlier(String project, MailboxItemEntity head, LocalDateTime now) {
    return Boolean.TRUE.equals(
        db.queryForObject(
            """
      select exists(select 1 from mb_mailbox_item i
      where i.queue_project_id=? and i.status='READY' and i.is_delete=0
        and i.queue_reason in ('WORKSPACE_CONCURRENCY','QUEUE_ORDER','WORKSPACE_TURNS','WORKSPACE_TIME','WORKSPACE_TOKENS')
        and i.available_at<=? and i.member_session_id<>?
        and (i.priority,i.create_time,i.id)<(?,?,?)
        and not exists(select 1 from mb_lease l where l.member_session_id=i.member_session_id and l.holder_worker_id is not null and l.expires_at>? and l.is_delete=0)
        and not exists(select 1 from mb_activation a where a.member_session_id=i.member_session_id and a.suspended_todo_id is not null and a.is_delete=0))
      """,
            Boolean.class,
            project,
            now,
            head.getMemberSessionId(),
            head.getPriority(),
            head.getCreateTime(),
            head.getId(),
            now));
  }

  void cancelTask(String id, LocalDateTime now) {
    db.update(
        """
      update mb_mailbox_item set status='CANCELLED',result_note='TASK_CANCELLED',version=version+1,update_time=?
      where task_id=? and status='READY' and is_delete=0
      """,
        now,
        id);
  }

  void sessionUnavailable(String session) {
    db.update(
        "update mb_mailbox_item set queue_reason='ACCESS_CHANGED' where member_session_id=? and queue_reason is not null and queue_reason<>'ACCESS_CHANGED' and status='READY' and is_delete=0",
        session);
  }

  void deferTeamConcurrency(
      List<MailboxItemEntity> items,
      String project,
      String team,
      long active,
      int limit,
      LocalDateTime now) {
    defer(items, project, team, "TEAM_CONCURRENCY", now);
    // The READY row stays locked until claimBatch commits. A different queue reason on a
    // later retry must not cause a second event for the same item.
    for (var item : items) {
      int first =
          db.update(
              """
              update mb_mailbox_item set concurrency_guarded=true
               where id=? and status='READY' and is_delete=0 and not concurrency_guarded
                 and queue_reason='TEAM_CONCURRENCY' and queue_team_id=?
              """,
              item.getId(),
              team);
      if (first != 1) continue;
      var subject =
          JsonNodeFactory.instance
              .objectNode()
              .put("queueItemId", item.getId())
              .put("reason", "TEAM_CONCURRENCY")
              .put("activeConcurrentTurns", active)
              .put("maxConcurrentTurnsPerTeam", limit);
      guard.recordGuardViolation(
          team,
          item.getTeamSessionId(),
          GuardFacade.CONCURRENCY_RULE,
          "DEFER",
          subject.toString(),
          null);
    }
  }

  private void defer(
      List<MailboxItemEntity> items,
      String project,
      String team,
      String reason,
      LocalDateTime now) {
    for (var item : items) {
      db.update(
          """
      update mb_mailbox_item set queue_project_id=?,queue_team_id=?,queue_reason=?,queued_at=coalesce(queued_at,?),update_time=?
      where id=? and status='READY' and queue_reason is distinct from ?
      """,
          project,
          team,
          reason,
          now,
          now,
          item.getId(),
          reason);
    }
  }
}
