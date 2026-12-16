package com.cimi.teams.task.application;

import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.domain.StageProgress;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StageHookLog {
  private final JdbcTemplate db;

  public StageHookLog(JdbcTemplate db) {
    this.db = db;
  }

  // 被门禁拒绝时外层任务事务会回滚，仍需保留本次求值记录。
  @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
  public void record(
      String task,
      String version,
      StageProgress progress,
      String result,
      long nanos,
      String reason,
      String actor) {
    insert(task, version, progress, result, nanos, reason, actor);
  }

  // 跳过授权必须与阶段修订在同一事务提交。
  @Transactional(propagation = Propagation.MANDATORY)
  public void skip(
      String task, String version, StageProgress progress, String reason, String actor) {
    insert(task, version, progress, "SKIPPED", 0, reason, actor);
  }

  public boolean hasResult(String task, String version, StageProgress progress, boolean skipped) {
    return Boolean.TRUE.equals(
        db.queryForObject(
            """
      select exists(select 1 from tk_stage_hook_log where task_id=? and workflow_version_id=?
      and stage_index=? and stage_revision=? and is_delete=0
      and case when ? then result='SKIPPED' else result in ('ERROR','TIMEOUT','BLOCKED') end)
      """,
            Boolean.class,
            task,
            version,
            progress.position(),
            progress.revision(),
            skipped));
  }

  private void insert(
      String task,
      String version,
      StageProgress progress,
      String result,
      long nanos,
      String reason,
      String actor) {
    db.update(
"""
insert into tk_stage_hook_log(id,task_id,workflow_version_id,stage_index,stage_revision,result,elapsed_nanos,reason,create_by,update_by)
values(?,?,?,?,?,?,?,?,?,?)
""",
        IdGenerator.nextId(),
        task,
        version,
        progress.position(),
        progress.revision(),
        result,
        nanos,
        reason,
        actor,
        actor);
  }
}
