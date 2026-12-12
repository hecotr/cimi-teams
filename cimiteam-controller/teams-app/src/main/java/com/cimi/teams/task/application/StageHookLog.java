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
