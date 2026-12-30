package com.cimi.teams.routine.application;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.routine.application.Routines.Draft;
import com.cimi.teams.routine.application.Routines.Receipt;
import com.cimi.teams.routine.application.Routines.Rule;
import com.cimi.teams.routine.application.Routines.Run;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/** Commands serialize on the rule. Task events use idempotent writes in the task transaction. */
@Repository
class RoutineStore {
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  RoutineStore(JdbcTemplate jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  private Instant instant(ResultSet rs, String field) throws SQLException {
    var stamp = rs.getTimestamp(field);
    return stamp == null ? null : stamp.toInstant();
  }

  private Timestamp stamp(Instant time) {
    return time == null ? null : Timestamp.from(time);
  }

  private Rule parseRule(ResultSet rs, int row) throws SQLException {
    return new Rule(
        rs.getString("id"),
        rs.getString("project_id"),
        rs.getString("owner_id"),
        rs.getString("client_key"),
        json.readValue(rs.getString("spec"), RoutineSpec.class),
        rs.getString("status"),
        rs.getInt("version"),
        instant(rs, "next_at"));
  }

  private Run parseRun(ResultSet rs, int row) throws SQLException {
    return new Run(
        rs.getString("id"),
        rs.getInt("rule_version"),
        rs.getString("trigger_type"),
        rs.getString("event_id"),
        rs.getString("action"),
        rs.getString("actor"),
        rs.getString("status"),
        rs.getString("task_id"),
        rs.getString("reason"),
        rs.getInt("attempt"),
        instant(rs, "due_at"),
        instant(rs, "occurred_at"));
  }

  List<Rule> rules(String project, String owner) {
    return jdbc.query(
        "select * from routine_rule where project_id=? and owner_id=? order by create_time desc",
        this::parseRule,
        project,
        owner);
  }

  Rule lock(String id) {
    return jdbc
        .query("select * from routine_rule where id=? for no key update", this::parseRule, id)
        .stream()
        .findFirst()
        .orElseThrow(RoutineStore::missing);
  }

  static BizException missing() {
    return new BizException(CommonErrorCode.COMMON_4040, "自动化或运行记录不存在");
  }

  Rule create(String project, String owner, Draft draft) {
    jdbc.update(
        """
        insert into routine_rule (id,project_id,owner_id,client_key,spec,status,create_by,update_by)
        values (?,?,?,?,?::jsonb,'草稿',?,?) on conflict (project_id,owner_id,client_key) do nothing
        """,
        IdGenerator.nextId(),
        project,
        owner,
        draft.clientKey(),
        json.writeValueAsString(draft.spec()),
        owner,
        owner);
    Rule rule =
        jdbc.queryForObject(
            "select * from routine_rule where project_id=? and owner_id=? and client_key=?",
            this::parseRule,
            project,
            owner,
            draft.clientKey());
    if (!Objects.equals(rule.spec(), draft.spec())) throw conflict();
    return rule;
  }

  static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "规则或授权已变更，请刷新后重试");
  }

  Rule change(Rule rule, RoutineSpec spec, String status, Instant due) {
    jdbc.update(
        """
        update routine_rule set spec=?::jsonb,status=?,version=version+1,next_at=?,update_time=now() where id=?
        """,
        json.writeValueAsString(spec),
        status,
        stamp(due),
        rule.id());
    jdbc.update(
        """
        update routine_run set status='已取消',reason='原规则或授权已变更，停止后续调度。',due_at=null,update_time=now()
        where rule_id=? and due_at is not null
        """,
        rule.id());
    return lock(rule.id());
  }

  void advance(Rule rule, Instant due) {
    jdbc.update(
        "update routine_rule set next_at=?,update_time=now() where id=?", stamp(due), rule.id());
  }

  List<Run> runs(String rule) {
    return jdbc.query(
        "select * from routine_run where rule_id=? order by occurred_at desc limit 200",
        this::parseRun,
        rule);
  }

  Run run(String rule, String run) {
    return jdbc
        .query("select * from routine_run where rule_id=? and id=?", this::parseRun, rule, run)
        .stream()
        .findFirst()
        .orElseThrow(RoutineStore::missing);
  }

  Receipt reserve(
      Rule rule,
      String key,
      String trigger,
      String event,
      String actor,
      Instant due,
      String reason) {
    var id = IdGenerator.nextId();
    int inserted =
        jdbc.update(
            """
            insert into routine_run (id,rule_id,rule_version,trigger_key,trigger_type,event_id,action,actor,status,due_at,reason,create_by,update_by)
            values (?,?,?,?,?,?,?,?,?,?,?,?,?) on conflict(rule_id,trigger_key) do nothing
            """,
            id,
            rule.id(),
            rule.version(),
            key,
            trigger,
            event,
            rule.spec().action(),
            actor,
            due == null ? "已跳过" : "排队中",
            stamp(due),
            reason,
            rule.owner(),
            rule.owner());
    if (inserted == 0)
      id =
          jdbc.queryForObject(
              "select id from routine_run where rule_id=? and trigger_key=?",
              String.class,
              rule.id(),
              key);
    return new Receipt(id, inserted == 0);
  }

  void finish(Run run, String status, String reason, String task, int attempt, Instant due) {
    jdbc.update(
        """
        update routine_run set status=?,reason=?,task_id=?,attempt=?,due_at=?,update_time=now() where id=?
        """,
        status,
        reason,
        task,
        attempt,
        stamp(due),
        run.id());
  }

  List<String> assigned(Rule rule) {
    return jdbc.queryForList(
        "select task_id from routine_run where rule_id=? and status='执行中' and task_id is not null",
        String.class,
        rule.id());
  }

  void closeTasks(String taskId, String status) {
    jdbc.update(
        "update routine_run set status=?,reason=?,update_time=now() where task_id=? and"
            + " status='执行中'",
        status,
        "关联任务" + status + "。",
        taskId);
  }

  List<Rule> dependencies(String team, String task) {
    return jdbc.query(
        """
        select * from routine_rule where status='已启用' and spec->>'trigger'='依赖'
        and spec->>'teamId'=? and spec->>'condition'=? order by id
        """,
        this::parseRule,
        team,
        task);
  }

  List<String> dueRules() {
    return jdbc.queryForList(
        "select id from routine_rule where status='已启用' and next_at <= now() order by next_at limit"
            + " 50",
        String.class);
  }

  record Pending(String rule, String id) {}

  List<Pending> pending() {
    return jdbc.query(
        "select rule_id,id from routine_run where due_at <= now() order by due_at,occurred_at limit"
            + " 50",
        (rs, row) -> new Pending(rs.getString(1), rs.getString(2)));
  }
}
