package com.cimi.teams.grant.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.grant.api.DelegationRevoked;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.SendNotificationCommand;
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
  private final NotificationFacade notifications;
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final AuditFacade audit;
  private final ApplicationEventPublisher events;

  public Delegations(
      NotificationFacade notifications,
      JdbcTemplate db,
      OrgFacade org,
      TaskFacade tasks,
      AuditFacade audit,
      ApplicationEventPublisher events) {
    this.notifications = notifications;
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
      Instant expiresAt,
      int version) {}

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
select id,task_id,member_id,connector,operation,expires_at,version from gr_delegation where create_by=? and revoked_at is null and expired_at is null and is_delete=0 and expires_at>clock_timestamp() order by create_time desc
""",
        (rs, n) ->
            new Delegation(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getTimestamp(6).toInstant(),
                rs.getInt(7)),
        actor);
  }

  public boolean active(
      String id, String task, String member, String connector, String operation, String actor) {
    var teams =
        db.queryForList(
"""
select team_id from gr_delegation where id=? and task_id=? and member_id=? and connector=? and operation=? and create_by=? and revoked_at is null and expired_at is null and is_delete=0 and expires_at>clock_timestamp()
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

  @Transactional(rollbackFor = Exception.class)
  public void renew(String id, Integer expected, Instant expires, String actor) {
    if (expected == null || expires == null || !expires.isAfter(Instant.now()))
      throw new BizException(CommonErrorCode.COMMON_4000, "请提供版本和有效的续期时间");
    var owner =
        db
            .query(
                "select team_id,member_id,task_id from gr_delegation where id=? and create_by=? and is_delete=0 for update",
                (rs, n) -> new Owner(rs.getString(1), rs.getString(2), rs.getString(3)),
                id,
                actor)
            .stream()
            .findFirst()
            .orElseThrow(this::denied);
    if (!eligible(owner.team(), owner.member(), actor)
        || tasks
            .findTaskById(owner.task())
            .filter(
                t ->
                    !t.archived()
                        && !"CANCELLED".equals(t.status())
                        && !"COMPLETED".equals(t.status()))
            .isEmpty()) throw denied();
    if (db.update(
            """
      update gr_delegation set expires_at=?,reminded_at=null,version=version+1,update_time=now(),update_by=?
      where id=? and version=? and revoked_at is null and expired_at is null and expires_at>clock_timestamp() and expires_at<?
      """,
            Timestamp.from(expires),
            actor,
            id,
            expected,
            Timestamp.from(expires))
        != 1) throw new BizException(CommonErrorCode.COMMON_4090, "委托已失效、版本冲突或未延长期限");
    record(actor, "grant.renew", id, owner.team());
  }

  private record Owner(String team, String member, String task) {}

  private record Due(
      String id, String owner, String team, String root, String member, boolean expired) {}

  @Transactional(rollbackFor = Exception.class)
  public void scan() {
    var due =
        db.query(
            """
      select id,create_by,team_id,root_task_id,member_id,expires_at<=statement_timestamp()
      from gr_delegation where is_delete=0 and revoked_at is null and expired_at is null
      and expires_at<=statement_timestamp()+interval '24 hours'
      and (reminded_at is null or expires_at<=statement_timestamp())
      order by expires_at,id limit 100 for update skip locked
      """,
            (rs, n) ->
                new Due(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getBoolean(6)));
    for (var grant : due) {
      if (grant.expired()) {
        db.update(
            "update gr_delegation set expired_at=now(),version=version+1,update_time=now(),update_by='SYSTEM' where id=?",
            grant.id());
        events.publishEvent(
            new DelegationRevoked(grant.team(), grant.root(), grant.member(), "SYSTEM"));
        record("SYSTEM", "grant.expire", grant.id(), grant.team());
      } else {
        db.update(
            "update gr_delegation set reminded_at=now(),update_time=now(),update_by='SYSTEM' where id=?",
            grant.id());
      }
      notifications.sendNotification(
          new SendNotificationCommand(
              grant.owner(),
              "SYSTEM",
              grant.expired() ? "DELEGATION_EXPIRED" : "DELEGATION_EXPIRING",
              "HIGH",
              grant.expired() ? "个人委托已到期" : "个人委托即将到期",
              grant.expired() ? "本次委托已失效，相关成员会话已隔离。" : "委托将在 24 小时内到期，如需继续使用请及时续期。",
              "DELEGATION",
              grant.id(),
              null));
    }
  }

  private BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "无委托操作权限");
  }

  @Transactional(rollbackFor = Exception.class)
  public void revoke(String id, String actor) {
    removeDelegation(id, actor, null);
  }

  void removeDelegation(String id, String actor, String adminTeam) {
    var rows =
        db.query(
"""
select team_id,root_task_id,member_id from gr_delegation where id=? and ((?::text is null and create_by=?) or team_id=?) and is_delete=0 for update
""",
            (rs, n) ->
                new DelegationRevoked(rs.getString(1), rs.getString(2), rs.getString(3), actor),
            id,
            adminTeam,
            actor,
            adminTeam);
    if (rows.isEmpty()) throw denied();
    if (db.update(
            "update gr_delegation set revoked_at=now(),update_time=now(),version=version+1,update_by=? where id=? and revoked_at is null and expired_at is null",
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
            "SYSTEM".equals(actor) ? "SYSTEM" : "USER",
            null,
            action,
            "DELEGATION",
            id,
            team,
            null,
            null,
            "SYSTEM".equals(actor) ? "SYSTEM" : "WEB",
            null,
            "SUCCESS"));
  }
}
