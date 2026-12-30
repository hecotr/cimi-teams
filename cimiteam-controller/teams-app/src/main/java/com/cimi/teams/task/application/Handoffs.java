package com.cimi.teams.task.application;

import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.Handoff;
import com.cimi.teams.task.api.HandoffReader;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.domain.TaskStatus;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class Handoffs implements HandoffReader {
  private final TaskFacade tasks;
  private final OrgFacade org;
  private final WorkspaceFacade workspace;
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final RowMapper<Handoff> mapper;

  public Handoffs(
      TaskFacade tasks,
      OrgFacade org,
      WorkspaceFacade workspace,
      JdbcTemplate db,
      ObjectMapper json) {
    this.tasks = tasks;
    this.org = org;
    this.workspace = workspace;
    this.db = db;
    this.json = json;
    this.mapper =
        (rs, n) ->
            new Handoff(
                rs.getString("id"),
                rs.getString("from_member"),
                rs.getString("to_member"),
                rs.getString("summary"),
                rs.getString("progress"),
                List.of(json.readValue(rs.getString("artifact_versions"), String[].class)));
  }

  private TaskDto authorized(String taskId, String actor) {
    var task =
        tasks
            .findTaskById(taskId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "任务不存在"));
    var team = org.requireActiveTeam(task.teamId());
    if (!actor.equals(team.ownerUserId())
        && org.findHumanMember(task.teamId(), actor)
            .filter(m -> "ACTIVE".equals(m.status()) && m.id().equals(task.assigneeMemberId()))
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4030, "仅团队所有者或当前执行者可交接");
    return task;
  }

  @Transactional(rollbackFor = Exception.class)
  public Handoff transfer(
      String taskId,
      int version,
      String target,
      String summary,
      String progress,
      List<String> artifacts,
      String actor) {
    var task = authorized(taskId, actor);
    if (task.version() != version
        || TaskStatus.fromName(task.status()).isTerminal()
        || task.assigneeMemberId() == null
        || task.assigneeMemberId().equals(target))
      throw new BizException(CommonErrorCode.COMMON_4090, "任务状态或版本不允许交接");
    if (summary == null
        || summary.isBlank()
        || progress == null
        || progress.isBlank()
        || target == null
        || org.findMemberById(task.teamId(), target)
            .filter(m -> "ACTIVE".equals(m.status()))
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4000, "请填写摘要、进度和有效接收人");
    var refs = artifacts == null ? List.<String>of() : artifacts;
    for (String ref : refs)
      if (ref == null || !workspace.belongsToRoot(ref, task.rootId()))
        throw new BizException(CommonErrorCode.COMMON_4000, "无效的任务产物引用");
    var handoff =
        new Handoff(
            IdGenerator.nextId(),
            task.assigneeMemberId(),
            target,
            summary,
            progress,
            List.copyOf(refs));
    tasks.assignTask(taskId, target, version, actor);
    db.update(
"""
insert into tk_handoff(id,task_id,task_version,from_member,to_member,summary,progress,artifact_versions,create_by,update_by)
values(?,?,?,?,?,?,?,cast(? as jsonb),?,?)
""",
        handoff.id(),
        taskId,
        version,
        handoff.fromMember(),
        target,
        summary,
        progress,
        json.writeValueAsString(refs),
        actor,
        actor);
    return handoff;
  }

  public List<Handoff> history(String taskId, String actor) {
    authorized(taskId, actor);
    return db.query(
        "select * from tk_handoff where task_id=? and is_delete=0 order by task_version",
        mapper,
        taskId);
  }

  @Override
  public Optional<Handoff> latestFor(String taskId, String member) {
    return db
        .query(
            "select h.* from tk_handoff h join tk_task t on t.id=h.task_id where h.task_id=? and t.assignee_member_id=? and h.is_delete=0 and t.is_delete=0 order by h.task_version desc limit 1",
            mapper,
            taskId,
            member)
        .stream()
        .findFirst()
        .filter(h -> h.toMember().equals(member));
  }
}
