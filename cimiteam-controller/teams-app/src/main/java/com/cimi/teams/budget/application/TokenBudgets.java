package com.cimi.teams.budget.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.DecideTodoCommand;
import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.TaskFacade;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenBudgets {
  private final JdbcTemplate db;
  private final AuditFacade audit;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final ApprovalFacade approvals;

  public TokenBudgets(
      JdbcTemplate db,
      OrgFacade org,
      TaskFacade tasks,
      ApprovalFacade approvals,
      AuditFacade audit) {
    this.audit = audit;
    this.db = db;
    this.org = org;
    this.tasks = tasks;
    this.approvals = approvals;
  }

  public record ExecutionLimits(Long turns, Long activeExecMs) {
    boolean exceeded(long turnsUsed, long activeMsUsed) {
      return (turns != null && turnsUsed >= turns)
          || (activeExecMs != null && activeMsUsed >= activeExecMs);
    }

    void validate() {
      if ((turns != null && turns <= 0) || (activeExecMs != null && activeExecMs <= 0)) {
        throw new BizException(CommonErrorCode.COMMON_4000, "执行次数和活跃时长上限必须为正数");
      }
    }
  }

  public record Limit(
      String id,
      long tokens,
      int version,
      String todoId,
      long used,
      ExecutionLimits execution,
      long turnsUsed,
      long activeMsUsed) {
    boolean exhausted() {
      return used >= tokens || execution.exceeded(turnsUsed, activeMsUsed);
    }
  }

  private record BudgetRow(
      String id, long tokens, int version, String todoId, ExecutionLimits execution) {}

  private void authorize(String team, String root, String actor) {
    if (org.findTeamById(team).filter(t -> actor.equals(t.ownerUserId())).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4030, "仅团队所有者可管理预算");
    if (root != null
        && tasks
            .findTaskById(root)
            .filter(t -> team.equals(t.teamId()) && root.equals(t.rootId()))
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4000, "请选择本团队根任务");
  }

  private Limit lookup(String team, String root, boolean lock) {
    var rows =
        db.query(
"""
select id,token_limit,version,todo_id,turn_limit,active_exec_limit_ms from bg_token_budget where team_id=? and root_task_id is not distinct from cast(? as varchar) and is_delete=0
"""
                + (lock ? " for update" : ""),
            (rs, n) ->
                new BudgetRow(
                    rs.getString(1),
                    rs.getLong(2),
                    rs.getInt(3),
                    rs.getString(4),
                    new ExecutionLimits(rs.getObject(5, Long.class), rs.getObject(6, Long.class))),
            team,
            root);
    if (rows.isEmpty()) return null;
    var row = rows.get(0);
    return db.queryForObject(
        """
        select coalesce(sum(input_tokens+output_tokens),0), count(*) filter (where kind='TURN'),
               coalesce(sum(active_exec_ms),0)
          from bg_usage_ledger
         where team_id=? and is_delete=0 and (cast(? as varchar) is null or root_task_id=?)
        """,
        (rs, n) ->
            new Limit(
                row.id(),
                row.tokens(),
                row.version(),
                row.todoId(),
                rs.getLong(1),
                row.execution(),
                rs.getLong(2),
                rs.getLong(3)),
        team,
        root,
        root);
  }

  private static String description(Limit limit) {
    if (limit == null) return "未设置";
    var exec = limit.execution();
    return limit.tokens()
        + " Token"
        + (exec.turns() == null ? "" : "、" + exec.turns() + " 次")
        + (exec.activeExecMs() == null ? "" : "、" + exec.activeExecMs() + " ms");
  }

  public Limit read(String team, String root, String actor) {
    authorize(team, root, actor);
    return lookup(team, root, false);
  }

  @Transactional(rollbackFor = Exception.class)
  public Limit set(String team, String root, long tokens, int version, String actor) {
    return set(team, root, tokens, version, null, actor);
  }

  /** Omitted execution settings preserve existing caps for clients that only edit tokens. */
  @Transactional(rollbackFor = Exception.class)
  public Limit set(
      String team, String root, long tokens, int version, ExecutionLimits execution, String actor) {
    authorize(team, root, actor);
    if (tokens <= 0) throw new BizException(CommonErrorCode.COMMON_4000, "预算必须为正数");
    var old = lookup(team, root, true);
    if (execution == null)
      execution = old == null ? new ExecutionLimits(null, null) : old.execution();
    execution.validate();
    if (old == null) {
      if (version != 0
          || db.update(
"""
insert into bg_token_budget(id,team_id,root_task_id,token_limit,turn_limit,active_exec_limit_ms,create_by,update_by) values(?,?,?,?,?,?,?,?) on conflict do nothing
""",
                  IdGenerator.nextId(),
                  team,
                  root,
                  tokens,
                  execution.turns(),
                  execution.activeExecMs(),
                  actor,
                  actor)
              != 1) throw conflict();
    } else {
      if (old.version() != version) throw conflict();
      String todo = old.todoId();
      if (todo != null
          && tokens > old.used()
          && !execution.exceeded(old.turnsUsed(), old.activeMsUsed())) {
        var request = approvals.findTodoById(todo).orElseThrow();
        if ("OPEN".equals(request.status()))
          approvals.decideTodo(
              new DecideTodoCommand(
                  todo, actor, "APPROVE", "已追加预算", null, "WORKBENCH", null, false, null));
        todo = null;
      }
      db.update(
          "update bg_token_budget set token_limit=?,turn_limit=?,active_exec_limit_ms=?,version=version+1,todo_id=?,update_by=?,update_time=now() where id=?",
          tokens,
          execution.turns(),
          execution.activeExecMs(),
          todo,
          actor,
          old.id());
    }
    Limit updated = lookup(team, root, false);
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "budget.configure",
            "TOKEN_BUDGET",
            updated.id(),
            team,
            (root == null ? "团队额度" : "任务 " + root + " 额度")
                + " "
                + description(old)
                + " → "
                + description(updated)
                + " · 版本 "
                + updated.version(),
            null,
            "WEB",
            null,
            "SUCCESS"));
    return updated;
  }

  private BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "预算版本已变更");
  }

  public record Quota(Long globalTokens, Long defaultTeamTokens, int version) {}

  public Quota quota() {
    return db.queryForObject(
        "select global_tokens,default_team_tokens,version from bg_platform_quota where id='platform'",
        (rs, n) ->
            new Quota(rs.getObject(1, Long.class), rs.getObject(2, Long.class), rs.getInt(3)));
  }

  @Transactional
  public Quota configure(Quota q, String actor) {
    if (q.globalTokens() != null && q.globalTokens() <= 0
        || q.defaultTeamTokens() != null && q.defaultTeamTokens() <= 0)
      throw new BizException(CommonErrorCode.COMMON_4000);
    if (db.update(
            "update bg_platform_quota set global_tokens=?,default_team_tokens=?,version=version+1,update_by=?,update_time=now() where id='platform' and version=?",
            q.globalTokens(),
            q.defaultTeamTokens(),
            actor,
            q.version())
        != 1) throw conflict();
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "quota.configure",
            "QUOTA",
            "platform",
            null,
            q.toString(),
            null,
            "WEB",
            null,
            "SUCCESS"));
    return quota();
  }

  public boolean blocked(String team, String root) {
    var limit = lookup(team, root, true);
    if (root == null) {
      var q = quota();
      if (q.globalTokens() != null
          && db.queryForObject(
                  "select coalesce(sum(input_tokens+output_tokens),0) from bg_usage_ledger where is_delete=0",
                  Long.class)
              >= q.globalTokens()) return true;
      if (limit == null
          && q.defaultTeamTokens() != null
          && db.queryForObject(
                  "select coalesce(sum(input_tokens+output_tokens),0) from bg_usage_ledger where team_id=? and is_delete=0",
                  Long.class,
                  team)
              >= q.defaultTeamTokens()) return true;
    }
    if (limit == null || !limit.exhausted()) return false;
    if (limit.todoId() == null) {
      String owner = org.findTeamById(team).orElseThrow().ownerUserId();
      var todo =
          approvals.createTodo(
              new CreateHumanTodoCommand(
                  "GENERAL_APPROVAL",
                  "预算已用尽，请追加额度",
                  "{\"used\":"
                      + limit.used()
                      + ",\"limit\":"
                      + limit.tokens()
                      + ",\"turnsUsed\":"
                      + limit.turnsUsed()
                      + ",\"turnLimit\":"
                      + limit.execution().turns()
                      + ",\"activeMsUsed\":"
                      + limit.activeMsUsed()
                      + ",\"activeMsLimit\":"
                      + limit.execution().activeExecMs()
                      + "}",
                  team,
                  null,
                  root,
                  "TOKEN_BUDGET",
                  limit.id(),
                  limit.version(),
                  null,
                  null,
                  owner,
                  null,
                  null,
                  null,
                  owner));
      db.update(
          "update bg_token_budget set todo_id=?,update_time=now() where id=?",
          todo.id(),
          limit.id());
      audit.record(
          new RecordAuditCommand(
              "system",
              "SYSTEM",
              null,
              "budget.blocked",
              "TOKEN_BUDGET",
              limit.id(),
              team,
              "已结算 "
                  + limit.used()
                  + " Token、"
                  + limit.turnsUsed()
                  + " 次、"
                  + limit.activeMsUsed()
                  + " ms · 上限 "
                  + description(limit)
                  + " · 待办 "
                  + todo.id(),
              null,
              "SYSTEM",
              null,
              "DENIED"));
    }
    return true;
  }
}
