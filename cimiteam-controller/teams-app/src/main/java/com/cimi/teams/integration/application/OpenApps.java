package com.cimi.teams.integration.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OpenApps {
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final AuditFacade audit;
  private final SecureRandom random = new SecureRandom();

  public OpenApps(JdbcTemplate db, OrgFacade org, AuditFacade audit) {
    this.db = db;
    this.org = org;
    this.audit = audit;
  }

  public record App(String id, String name, boolean revoked) {}

  public record Issued(App app, String key) {
    @Override
    public String toString() {
      return "Issued[app=" + app + "]";
    }
  }

  public record Event(long sequence, String eventId, String kind, String refId, String status) {}

  public record Call(LocalDateTime time, String outcome, long after, int count) {}

  private record Access(String id, String team, String owner, boolean revoked) {}

  private void owner(String team, String user) {
    if (user == null || !user.equals(org.requireActiveTeam(team).ownerUserId()))
      throw new BizException(CommonErrorCode.COMMON_4030);
  }

  private static String digest(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  @Transactional
  public Issued issue(String team, String user, String name) {
    if (!org.lockActiveOwnership(team, user)) throw new BizException(CommonErrorCode.COMMON_4030);
    if (name == null || name.isBlank() || name.length() > 100)
      throw new BizException(CommonErrorCode.COMMON_4000, "应用名称需为 1 到 100 字符");
    byte[] secret = new byte[32];
    random.nextBytes(secret);
    String key = "ct_" + Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    var app = new App(IdGenerator.nextId(), name.strip(), false);
    db.update(
        "insert into int_open_app(id,team_id,name,digest,create_by) values(?,?,?,?,?)",
        app.id(),
        team,
        app.name(),
        digest(key),
        user);
    recordChange(team, user, app.id(), "issue");
    return new Issued(app, key);
  }

  public List<App> list(String team, String user) {
    owner(team, user);
    return db.query(
        "select id,name,revoked from int_open_app where team_id=? and is_delete=0 order by id",
        (r, i) -> new App(r.getString(1), r.getString(2), r.getBoolean(3)),
        team);
  }

  @Transactional
  public boolean revoke(String team, String user, String id) {
    owner(team, user);
    int changed =
        db.update(
            "update int_open_app set revoked=true, update_by=?,update_time=now() where team_id=? and id=? and not revoked and is_delete=0",
            user,
            team,
            id);
    if (changed == 1) recordChange(team, user, id, "revoke");
    return changed == 1;
  }

  @org.springframework.context.event.EventListener
  @Transactional
  public void transfer(com.cimi.teams.org.api.TeamOwnerChanged event) {
    revokeAll(event.teamId(), event.actor());
  }

  @org.springframework.context.event.EventListener
  @Transactional
  public void archive(com.cimi.teams.org.api.TeamArchivedEvent event) {
    revokeAll(event.teamId(), event.operatorUserId());
  }

  private void revokeAll(String team, String actor) {
    for (String id :
        db.queryForList(
            "select id from int_open_app where team_id=? and not revoked and is_delete=0 order by id for update",
            String.class,
            team)) {
      db.update(
          "update int_open_app set revoked=true, update_by=?,update_time=now() where id=?",
          actor,
          id);
      recordChange(team, actor, id, "revoke");
    }
  }

  private void recordChange(String team, String user, String id, String action) {
    audit.record(
        new RecordAuditCommand(
            user,
            "USER",
            null,
            "open.app." + action,
            "OPEN_APP",
            id,
            team,
            null,
            null,
            "WEB",
            null,
            "SUCCESS"));
  }

  public List<Call> calls(String team, String user, String id) {
    owner(team, user);
    return db.query(
        """
        select c.create_time,c.outcome,c.after_seq,c.result_count from int_open_call c
        join int_open_app a on a.id=c.app_id where a.team_id=? and a.id=? and a.is_delete=0 and c.is_delete=0
        order by c.create_time desc,c.id desc limit 100
        """,
        (r, i) ->
            new Call(
                r.getObject(1, LocalDateTime.class), r.getString(2), r.getLong(3), r.getInt(4)),
        team,
        id);
  }

  @Transactional(noRollbackFor = BizException.class)
  public List<Event> read(String key, long after) {
    if (key == null || !key.matches("ct_[A-Za-z0-9_-]{43}")) throw denied();
    var app =
        db
            .query(
                "select id,team_id,create_by,revoked from int_open_app where digest=? and is_delete=0 for share",
                (r, i) ->
                    new Access(r.getString(1), r.getString(2), r.getString(3), r.getBoolean(4)),
                digest(key))
            .stream()
            .findFirst()
            .orElseThrow(OpenApps::denied);
    if (app.revoked()
        || org.findTeamById(app.team())
            .filter(t -> "ACTIVE".equals(t.status()) && app.owner().equals(t.ownerUserId()))
            .isEmpty()) {
      log(app.id(), "DENIED", after, 0);
      throw denied();
    }
    if (after < 0) {
      log(app.id(), "INVALID", after, 0);
      throw new BizException(CommonErrorCode.COMMON_4000, "游标不能为负数");
    }
    var events =
        db.query(
            """
       select seq,event_id,kind,ref_id,status from int_open_event
       where app_id=? and seq>? and is_delete=0 order by seq limit 100
       """,
            (r, i) ->
                new Event(
                    r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5)),
            app.id(),
            after);
    log(app.id(), "SUCCESS", after, events.size());
    return events;
  }

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4010, "应用凭证无效");
  }

  private void log(String id, String outcome, long after, int count) {
    db.update(
        "insert into int_open_call(id,app_id,outcome,after_seq,result_count) values(?,?,?,?,?)",
        IdGenerator.nextId(),
        id,
        outcome,
        after,
        count);
  }
}
