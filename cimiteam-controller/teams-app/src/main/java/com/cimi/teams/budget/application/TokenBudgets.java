package com.cimi.teams.budget.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.DecideTodoCommand;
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
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final ApprovalFacade approvals;

  public TokenBudgets(JdbcTemplate db, OrgFacade org, TaskFacade tasks, ApprovalFacade approvals) {
    this.db = db;
    this.org = org;
    this.tasks = tasks;
    this.approvals = approvals;
  }

  public record Limit(String id, long tokens, int version, String todoId, long used) {}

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
select id,token_limit,version,todo_id from bg_token_budget where team_id=? and root_task_id is not distinct from cast(? as varchar) and is_delete=0
"""
                + (lock ? " for update" : ""),
            (rs, n) -> new Limit(rs.getString(1), rs.getLong(2), rs.getInt(3), rs.getString(4), 0),
            team,
            root);
    if (rows.isEmpty()) return null;
    var row = rows.get(0);
    long used =
        db.queryForObject(
"""
select coalesce(sum(input_tokens+output_tokens),0) from bg_usage_ledger where team_id=? and is_delete=0 and (cast(? as varchar) is null or root_task_id=?)
""",
            Long.class,
            team,
            root,
            root);
    return new Limit(row.id(), row.tokens(), row.version(), row.todoId(), used);
  }

  public Limit read(String team, String root, String actor) {
    authorize(team, root, actor);
    return lookup(team, root, false);
  }

  @Transactional(rollbackFor = Exception.class)
  public Limit set(String team, String root, long tokens, int version, String actor) {
    authorize(team, root, actor);
    if (tokens <= 0) throw new BizException(CommonErrorCode.COMMON_4000, "预算必须为正数");
    var old = lookup(team, root, true);
    if (old == null) {
      if (version != 0
          || db.update(
"""
insert into bg_token_budget(id,team_id,root_task_id,token_limit,create_by,update_by) values(?,?,?,?,?,?) on conflict do nothing
""",
                  IdGenerator.nextId(),
                  team,
                  root,
                  tokens,
                  actor,
                  actor)
              != 1) throw conflict();
    } else {
      if (old.version() != version) throw conflict();
      String todo = old.todoId();
      if (todo != null && tokens > old.used()) {
        var request = approvals.findTodoById(todo).orElseThrow();
        if ("OPEN".equals(request.status()))
          approvals.decideTodo(
              new DecideTodoCommand(
                  todo, actor, "APPROVE", "已追加预算", null, "WORKBENCH", null, false, null));
        todo = null;
      }
      db.update(
          "update bg_token_budget set token_limit=?,version=version+1,todo_id=?,update_by=?,update_time=now() where id=?",
          tokens,
          todo,
          actor,
          old.id());
    }
    return lookup(team, root, false);
  }

  private BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "预算版本已变更");
  }

  public boolean blocked(String team, String root) {
    var limit = lookup(team, root, true);
    if (limit == null || limit.used() < limit.tokens()) return false;
    if (limit.todoId() == null) {
      String owner = org.findTeamById(team).orElseThrow().ownerUserId();
      var todo =
          approvals.createTodo(
              new CreateHumanTodoCommand(
                  "GENERAL_APPROVAL",
                  "预算已用尽，请追加额度",
                  "{\"used\":" + limit.used() + ",\"limit\":" + limit.tokens() + "}",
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
    }
    return true;
  }
}
