package com.cimi.teams.ops.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.ops.domain.PilotMetrics;
import com.cimi.teams.ops.domain.PilotMetrics.Sample;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class PilotSamples {
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final AuditFacade audit;

  public PilotSamples(JdbcTemplate db, ObjectMapper json, AuditFacade audit) {
    this.db = db;
    this.json = json;
    this.audit = audit;
  }

  @Transactional
  public int save(Sample s, String actor) {
    s.validate();
    var ids =
        db.queryForList(
            """
 insert into ops_pilot_sample(id,scenario,route,sample_key,revision,sample,create_by,update_by)
 values(?,?,?,?,?,?::jsonb,?,?)
 on conflict(scenario,route,sample_key) do update set revision=excluded.revision,sample=excluded.sample,update_by=excluded.update_by,update_time=now()
 where ops_pilot_sample.revision<excluded.revision returning id
 """,
            String.class,
            IdGenerator.nextId(),
            s.scenario().name(),
            s.route().name(),
            s.sampleKey(),
            s.revision(),
            json.writeValueAsString(s),
            actor,
            actor);
    if (ids.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4090, "试点样本修订号冲突");
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "pilot.save",
            "PILOT_SAMPLE",
            ids.get(0),
            null,
            "revision=" + s.revision(),
            null,
            "WEB",
            null,
            "SUCCESS"));
    return s.revision();
  }

  public PilotMetrics.Report report() {
    return PilotMetrics.report(
        db.query(
            "select sample from ops_pilot_sample where is_delete=0 order by scenario,route,sample_key",
            (rs, n) -> json.readValue(rs.getString(1), Sample.class)));
  }
}
