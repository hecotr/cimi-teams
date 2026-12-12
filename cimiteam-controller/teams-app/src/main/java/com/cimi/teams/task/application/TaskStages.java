package com.cimi.teams.task.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.Stage;
import com.cimi.teams.definition.api.StageExitPolicy;
import com.cimi.teams.definition.api.WorkflowVersions;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.task.api.TaskCreatedEvent;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.task.domain.StageProgress;
import com.cimi.teams.task.domain.TaskStatus;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskStages implements com.cimi.teams.task.api.TaskWorkflow {
  @Override
  public java.util.List<String> reviewers(String taskId) {
    var version = snapshot(taskId, false).version();
    return version == null ? java.util.List.of() : versions.reviewers(version);
  }

  private final StageHookLog hooks;
  private final AuditFacade audit;
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final DefinitionFacade definitions;
  private final WorkflowVersions versions;

  public TaskStages(
      StageHookLog hooks,
      AuditFacade audit,
      JdbcTemplate db,
      OrgFacade org,
      DefinitionFacade definitions,
      WorkflowVersions versions) {
    this.hooks = hooks;
    this.audit = audit;
    this.db = db;
    this.org = org;
    this.definitions = definitions;
    this.versions = versions;
  }

  public enum Action {
    APPROVE,
    ADVANCE,
    ROLLBACK
  }

  public record View(String versionId, Stage stage, StageProgress progress) {}

  private record Snapshot(
      String team, String version, StageProgress progress, TaskStatus status, boolean paused) {}

  @EventListener
  public void capture(TaskCreatedEvent event) {
    if (event.parentId() != null) {
      db.update(
"""
update tk_task set workflow_version_id=(select workflow_version_id from tk_task where id=?)
where id=? and workflow_version_id is null
""",
          event.rootId(),
          event.taskId());
      return;
    }
    var definition = definitions.getEffectiveDefinitionForTeam(event.teamId());
    db.update(
        "update tk_task set workflow_version_id=? where id=? and workflow_version_id is null",
        definition.versionId(),
        event.taskId());
  }

  private Snapshot load(String id, String actor, boolean edit) {
    var row = snapshot(id, edit);
    var team =
        org.findTeamById(row.team())
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "团队不存在"));
    if (!actor.equals(team.ownerUserId())
        && (edit
            || org.findHumanMember(row.team(), actor)
                .filter(m -> "ACTIVE".equals(m.status()))
                .isEmpty())) throw new BizException(CommonErrorCode.COMMON_4030, "无阶段操作权限");
    if (row.version() == null
        || (edit && (!"ACTIVE".equals(team.status()) || row.paused() || row.status().isTerminal())))
      throw new BizException(CommonErrorCode.COMMON_4090, "任务不可操作");
    return row;
  }

  private Snapshot snapshot(String id, boolean edit) {
    var rows =
        db.query(
"""
select team_id,workflow_version_id,stage_index,stage_revision,stage_approved,status,paused
from tk_task where id=? and is_delete=0
"""
                + (edit ? " for update" : ""),
            (rs, n) ->
                new Snapshot(
                    rs.getString(1),
                    rs.getString(2),
                    new StageProgress(rs.getInt(3), rs.getInt(4), rs.getBoolean(5)),
                    TaskStatus.valueOf(rs.getString(6)),
                    rs.getBoolean(7)),
            id);
    if (rows.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4040, "任务不存在");
    return rows.get(0);
  }

  @EventListener
  @org.springframework.core.annotation.Order(Ordered.HIGHEST_PRECEDENCE)
  public void enforceCompletion(TaskStatusChangedEvent event) {
    if (!TaskStatus.COMPLETED.name().equals(event.toStatus())) return;
    var row = snapshot(event.taskId(), true);
    if (row.version() == null) return;
    var plan = versions.stages(row.version());
    if (plan.isEmpty()) return;
    var progress = row.progress();
    Stage last = plan.get(plan.size() - 1);
    if (progress.position() != plan.size() - 1
        || (last.approvalRequired() && !progress.approved())
        || !childrenReady(event.taskId(), last))
      throw new BizException(CommonErrorCode.COMMON_4090, "任务尚未通过末阶段门禁");
    checkHook(event.taskId(), row, last, event.operatorId());
  }

  public View read(String id, String actor) {
    var row = load(id, actor, false);
    var plan = versions.stages(row.version());
    if (plan.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4090, "任务未启用阶段");
    return new View(row.version(), plan.get(row.progress().position()), row.progress());
  }

  @Transactional(rollbackFor = Exception.class)
  public View move(String id, Action action, int expected, String actor) {
    var row = load(id, actor, true);
    var plan = versions.stages(row.version());
    var current = row.progress();
    if (plan.isEmpty() || expected != current.revision())
      throw new BizException(CommonErrorCode.COMMON_4090, "未启用阶段或版本已变更");
    var stage = plan.get(current.position());
    var next =
        switch (action) {
          case APPROVE -> {
            if (!stage.approvalRequired() && stage.exitHook() == null)
              throw new BizException(CommonErrorCode.COMMON_4090, "无需审批");
            yield current.approve();
          }
          case ROLLBACK -> current.rollback();
          case ADVANCE ->
              current.advance(plan.size(), stage.approvalRequired(), childrenReady(id, stage));
        };
    if (action == Action.ADVANCE) checkHook(id, row, stage, actor);
    db.update(
"""
update tk_task set stage_index=?,stage_revision=?,stage_approved=?,update_by=?,update_time=now(),version=version+1 where id=?
""",
        next.position(),
        next.revision(),
        next.approved(),
        actor,
        id);
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "stage." + action.name().toLowerCase(java.util.Locale.ROOT),
            "TASK",
            id,
            row.team(),
            "revision=" + next.revision() + ", position=" + next.position(),
            null,
            "WEB",
            null,
            "SUCCESS"));
    return new View(row.version(), plan.get(next.position()), next);
  }

  private boolean childrenReady(String id, Stage stage) {
    return !stage.allChildrenCompleted()
        || Boolean.TRUE.equals(
            db.queryForObject(
"""
select not exists(select 1 from tk_task where parent_id=? and is_delete=0 and status<>'COMPLETED')
""",
                Boolean.class,
                id));
  }

  private void checkHook(String id, Snapshot row, Stage stage, String actor) {
    if (stage.exitHook() == null) return;
    long count =
        db.queryForObject(
            "select count(*) from tk_task where parent_id=? and is_delete=0 and status<>'COMPLETED'",
            Long.class,
            id);
    long start = System.nanoTime();
    boolean passed;
    try {
      passed = StageExitPolicy.allows(stage.exitHook(), row.progress().approved(), count);
    } catch (BizException e) {
      hooks.record(
          id, row.version(), row.progress(), "ERROR", System.nanoTime() - start, "CEL 求值失败", actor);
      throw e;
    }
    hooks.record(
        id,
        row.version(),
        row.progress(),
        passed ? "PASSED" : "BLOCKED",
        System.nanoTime() - start,
        passed ? null : "退出条件未满足",
        actor);
    if (!passed) throw new BizException(CommonErrorCode.COMMON_4090, "阶段退出条件未满足");
  }
}
