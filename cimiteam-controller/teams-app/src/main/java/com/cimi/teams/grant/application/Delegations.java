package com.cimi.teams.grant.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.grant.api.DelegationRevoked;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.TaskFacade;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Delegations {
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final AuditFacade audit;
  private final ApplicationEventPublisher events;

  public Delegations(
      JdbcTemplate db,
      OrgFacade org,
      TaskFacade tasks,
      AuditFacade audit,
      ApplicationEventPublisher events) {
    this.db = db;
    this.org = org;
    this.tasks = tasks;
    this.audit = audit;
    this.events = events;
  }

  public record Delegation(
      String id,
      String taskId,
      String memberId,
      String connector,
      String operation,
      Instant expiresAt) {}

  private boolean eligible(String team, String member, String actor) {
    return org.findTeamById(team).filter(t -> "ACTIVE".equals(t.status())).isPresent()
        && org.findHumanMember(team, actor).filter(m -> "ACTIVE".equals(m.status())).isPresent()
        && org.findMemberById(team, member)
            .filter(m -> "ACTIVE".equals(m.status()) && "AGENT".equals(m.memberType()))
            .isPresent();
  }

  @Transactional(rollbackFor = Exception.class)
  public String delegate(
      String taskId,
      String member,
      String connector,
      String operation,
      Instant expires,
      String actor) {
    var task =
        tasks
            .findTaskById(taskId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "任务不存在"));
    if (member == null
        || member.isBlank()
        || connector == null
        || connector.isBlank()
        || connector.length() > 128
        || operation == null
        || operation.isBlank()
        || operation.length() > 64
        || expires == null
        || !expires.isAfter(Instant.now()))
      throw new BizException(CommonErrorCode.COMMON_4000, "成员、连接器、操作或期限无效");
    if (!eligible(task.teamId(), member, actor)) throw denied();
    String id = IdGenerator.nextId();
    db.update(
"""
insert into gr_delegation(id,team_id,task_id,root_task_id,member_id,connector,operation,expires_at,create_by,update_by)
values(?,?,?,?,?,?,?,?,?,?)
""",
        id,
        task.teamId(),
        taskId,
        task.rootId(),
        member,
        connector,
        operation,
        Timestamp.from(expires),
        actor,
        actor);
    record(actor, "grant.delegate", id, task.teamId());
    return id;
  }

  public List<Delegation> list(String actor) {
    return db.query(
"""
select id,task_id,member_id,connector,operation,expires_at from gr_delegation where create_by=? and revoked_at is null and is_delete=0 and expires_at>clock_timestamp() order by create_time desc
""",
        (rs, n) ->
            new Delegation(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getTimestamp(6).toInstant()),
        actor);
  }

  public boolean active(
      String id, String task, String member, String connector, String operation, String actor) {
    var teams =
        db.queryForList(
"""
select team_id from gr_delegation where id=? and task_id=? and member_id=? and connector=? and operation=? and create_by=? and revoked_at is null and is_delete=0 and expires_at>clock_timestamp()
""",
            String.class,
            id,
            task,
            member,
            connector,
            operation,
            actor);
    return !teams.isEmpty() && eligible(teams.get(0), member, actor);
  }

  private BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "无委托操作权限");
  }

  @Transactional(rollbackFor = Exception.class)
  public void revoke(String id, String actor) {
    var rows =
        db.query(
"""
select team_id,root_task_id,member_id from gr_delegation where id=? and create_by=? and is_delete=0 for update
""",
            (rs, n) ->
                new DelegationRevoked(rs.getString(1), rs.getString(2), rs.getString(3), actor),
            id,
            actor);
    if (rows.isEmpty()) throw denied();
    if (db.update(
            "update gr_delegation set revoked_at=now(),update_time=now(),update_by=? where id=? and revoked_at is null",
            actor,
            id)
        == 0) return;
    events.publishEvent(rows.get(0));
    record(actor, "grant.revoke", id, rows.get(0).teamId());
  }

  private void record(String actor, String action, String id, String team) {
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            action,
            "DELEGATION",
            id,
            team,
            null,
            null,
            "WEB",
            null,
            "SUCCESS"));
  }
}
