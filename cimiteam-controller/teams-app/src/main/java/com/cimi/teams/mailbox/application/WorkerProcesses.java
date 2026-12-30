package com.cimi.teams.mailbox.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerProcesses {
  private final JdbcTemplate db;
  private final AuditFacade audit;

  public WorkerProcesses(JdbcTemplate db, AuditFacade audit) {
    this.db = db;
    this.audit = audit;
  }

  public record Report(String instance, String activation, long idleSeconds, boolean stopped) {}

  public record State(
      String instance,
      String worker,
      String session,
      long idleSeconds,
      LocalDateTime observedAt,
      boolean stopping) {}

  @Transactional
  public List<String> report(String worker, List<Report> reports) {
    if (reports.isEmpty()) return List.of();
    if (reports.size() > 1000) throw new BizException(CommonErrorCode.COMMON_4000);
    for (var p : reports) {
      if (p.instance().isBlank() || p.instance().length() > 64 || p.idleSeconds() < 0)
        throw new BizException(CommonErrorCode.COMMON_4000);
      db.update(
          """
 insert into mb_worker_process(id,worker_id,member_session_id,idle_seconds,stopped_at)
 select ?,worker_id,member_session_id,?,case when ? then now() end from mb_activation
 where id=? and worker_id=? and is_delete=0
 on conflict(id) do update set observed_at=now(),idle_seconds=excluded.idle_seconds,stopped_at=excluded.stopped_at,update_time=now()
 where mb_worker_process.worker_id=excluded.worker_id and mb_worker_process.member_session_id=excluded.member_session_id
 and mb_worker_process.stopped_at is null
 """,
          p.instance(),
          p.idleSeconds(),
          p.stopped(),
          p.activation(),
          worker);
    }
    return db.queryForList(
        "select id from mb_worker_process where worker_id=? and stop_requested_at is not null and stopped_at is null and is_delete=0 order by id",
        String.class,
        worker);
  }

  public List<State> list() {
    return db.query(
        "select id,worker_id,member_session_id,idle_seconds,observed_at,stop_requested_at is not null from mb_worker_process where is_delete=0 and stopped_at is null order by observed_at desc,id",
        (r, n) ->
            new State(
                r.getString(1),
                r.getString(2),
                r.getString(3),
                r.getLong(4),
                r.getTimestamp(5).toLocalDateTime(),
                r.getBoolean(6)));
  }

  @Transactional
  public void stop(String id, String reason, String actor) {
    if (reason == null || reason.isBlank() || reason.length() > 512)
      throw new BizException(CommonErrorCode.COMMON_4000);
    if (db.update(
            "update mb_worker_process set stop_requested_at=now(),update_by=?,update_time=now() where id=? and stopped_at is null and stop_requested_at is null and is_delete=0",
            actor,
            id)
        != 1) throw new BizException(CommonErrorCode.COMMON_4090);
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "process.stop.request",
            "PROCESS",
            id,
            null,
            reason,
            null,
            "WEB",
            null,
            "SUCCESS"));
  }
}
