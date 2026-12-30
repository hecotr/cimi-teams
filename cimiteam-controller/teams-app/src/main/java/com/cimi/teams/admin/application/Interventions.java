package com.cimi.teams.admin.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.task.api.TaskFacade;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Interventions {
  private final JdbcTemplate db;
  private final TaskFacade tasks;
  private final AuditFacade audit;

  public Interventions(JdbcTemplate db, TaskFacade tasks, AuditFacade audit) {
    this.db = db;
    this.tasks = tasks;
    this.audit = audit;
  }

  public record Pending(
      String id, String taskId, int version, String command, String reason, String requester) {}

  public enum Decision {
    APPROVE,
    REJECT
  }

  private void check(TeamsPrincipal user) {
    if (!user.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new BizException(CommonErrorCode.COMMON_4030);
  }

  private void validate(String note) {
    if (note == null || note.isBlank() || note.length() > 512)
      throw new BizException(CommonErrorCode.COMMON_4000);
  }

  private static final String QUERY =
      "select id,task_id,task_version,command,reason,create_by from ops_intervention where decision is null and is_delete=0";
  private static final org.springframework.jdbc.core.RowMapper<Pending> ROW =
      (r, n) ->
          new Pending(
              r.getString(1),
              r.getString(2),
              r.getInt(3),
              r.getString(4),
              r.getString(5),
              r.getString(6));

  public List<Pending> pending(TeamsPrincipal user) {
    check(user);
    return db.query(QUERY + " order by create_time,id", ROW);
  }

  @Transactional
  public String request(String taskId, String reason, TeamsPrincipal user) {
    check(user);
    validate(reason);
    var task =
        tasks.findTaskById(taskId).orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
    String command =
        switch (task.status()) {
          case "BLOCKED" -> "UNBLOCK";
          case "PAUSED" -> "RESUME";
          default -> throw new BizException(CommonErrorCode.COMMON_4090);
        };
    String id = IdGenerator.nextId();
    if (db.update(
            "insert into ops_intervention(id,task_id,task_version,command,reason,create_by,update_by) values(?,?,?,?,?,?,?) on conflict do nothing",
            id,
            taskId,
            task.version(),
            command,
            reason,
            user.userId(),
            user.userId())
        != 1) throw new BizException(CommonErrorCode.COMMON_4090);
    log(user, id, taskId, "REQUEST", reason);
    return id;
  }

  @Transactional
  public void review(String id, Decision decision, String note, TeamsPrincipal user) {
    check(user);
    validate(note);
    var p =
        db.query(QUERY + " and id=? for update", ROW, id).stream()
            .findFirst()
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4090));
    if (p.requester().equals(user.userId())) throw new BizException(CommonErrorCode.COMMON_4030);
    if (decision == Decision.APPROVE)
      tasks.transitionStatus(p.taskId(), p.command(), p.reason(), p.version(), user.userId());
    db.update(
        "update ops_intervention set decision=?,review_note=?,update_by=?,update_time=now() where id=?",
        decision.name(),
        note,
        user.userId(),
        id);
    log(user, id, p.taskId(), decision.name(), note);
  }

  private void log(TeamsPrincipal user, String id, String task, String action, String note) {
    audit.record(
        new RecordAuditCommand(
            user.userId(),
            "USER",
            null,
            "intervention." + action,
            "TASK",
            task,
            null,
            id + " " + note,
            null,
            "WEB",
            null,
            "SUCCESS"));
  }
}
