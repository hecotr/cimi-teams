package com.cimi.teams.task.application;

import com.cimi.teams.definition.api.AutonomyPolicy;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.task.infrastructure.TaskMapper;
import java.util.List;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class TaskMaintenance {
  private final org.mybatis.spring.SqlSessionTemplate sqlSession;
  private final TaskFacade tasks;
  private final TaskMapper mapper;
  private final TaskAutonomy autonomy;
  private final OrgFacade org;
  private final JdbcTemplate db;
  private final ApplicationEventPublisher events;
  private final ObjectMapper json;

  public TaskMaintenance(
      org.mybatis.spring.SqlSessionTemplate sqlSession,
      TaskFacade tasks,
      TaskMapper mapper,
      TaskAutonomy autonomy,
      OrgFacade org,
      JdbcTemplate db,
      ApplicationEventPublisher events,
      ObjectMapper json) {
    this.sqlSession = sqlSession;
    this.tasks = tasks;
    this.mapper = mapper;
    this.autonomy = autonomy;
    this.org = org;
    this.db = db;
    this.events = events;
    this.json = json;
  }

  private TaskDto read(String id) {
    // JDBC row locks and writes bypass the MyBatis transaction cache.
    sqlSession.clearCache();
    return tasks.findTaskById(id).orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
  }

  private TaskDto authorize(String id, String actor, Integer version) {
    var t = read(id);
    var m =
        org.findHumanMember(t.teamId(), actor)
            .filter(a -> "ACTIVE".equals(a.status()))
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030));
    if (version == null) return t;
    org.requireActiveTeam(t.teamId());
    if ("OBSERVER".equals(m.teamRole())
        || !(Set.of("OWNER", "ADMIN").contains(m.teamRole())
            || m.id().equals(t.businessOwnerMemberId())
            || m.id().equals(t.creatorMemberId())))
      throw new BizException(CommonErrorCode.COMMON_4030);
    db.queryForList(
        "select id from tk_task where root_id=? and is_delete=0 order by id for update",
        String.class,
        t.rootId());
    t = read(id);
    if (!version.equals(t.version())) throw new BizException(CommonErrorCode.COMMON_4090);
    if (t.archived()) throw new BizException(CommonErrorCode.COMMON_4091);
    return t;
  }

  private void log(
      TaskDto task, String operator, String operation, String field, Object before, Object after) {
    db.update(
        """
 insert into tk_task_activity(id,task_id,root_id,operation,changes,actor_id,actor_type,source,create_by,update_by)
 values(?,?,?,?,jsonb_build_array(jsonb_build_object('field',?::text,'from',?::jsonb,'to',?::jsonb)),?,'USER','WEB',?,?)
 """,
        IdGenerator.nextId(),
        task.id(),
        task.rootId(),
        operation,
        field,
        json.writeValueAsString(before),
        json.writeValueAsString(after),
        operator,
        operator,
        operator);
  }

  public List<String> labels(String id, String actor) {
    authorize(id, actor, null);
    return db.queryForList(
        "select jsonb_array_elements_text(labels) from tk_task where id=? and is_delete=0",
        String.class,
        id);
  }

  @Transactional
  public List<String> labels(String id, List<String> labels, int version, String actor) {
    var task = authorize(id, actor, version);
    if (labels == null
        || labels.stream().anyMatch(l -> l == null || l.isBlank() || l.length() > 64))
      throw new BizException(CommonErrorCode.COMMON_4000);
    var clean = labels.stream().map(String::strip).distinct().sorted().toList();
    var previous = labels(id, actor);
    if (!clean.equals(previous)) {
      db.update(
          "update tk_task set labels=?::jsonb,version=version+1,update_time=now(),update_by=? where id=?",
          json.writeValueAsString(clean),
          actor,
          id);
      log(task, actor, "LABELS", "labels", previous, clean);
    }
    return clean;
  }

  @Transactional
  public TaskDto move(String id, String parentId, int version, String actor) {
    var t = authorize(id, actor, version);
    var parent = read(parentId);
    if (t.parentId() == null
        || !t.rootId().equals(parent.rootId())
        || parent.archived()
        || Set.of("CANCELLED", "COMPLETED", "ARCHIVED").contains(parent.status()))
      throw new BizException(CommonErrorCode.COMMON_4091);
    autonomy.require(mapper.selectById(parentId), actor, AutonomyPolicy.SPLIT);
    if (t.parentId().equals(parentId)) return t;
    int changed =
        db.update(
            """
 with recursive subtree as (
 select id from tk_task where id=?
 union select c.id from tk_task c join subtree s on c.parent_id=s.id where c.is_delete=0
 )
 update tk_task set parent_id=case when id=? then ? else parent_id end,depth=depth+?,
 version=version+1,update_by=?,update_time=now()
 where id in(select id from subtree) and not exists(select 1 from subtree where id=?)
 """,
            id,
            id,
            parentId,
            parent.depth() + 1 - t.depth(),
            actor,
            parentId);
    if (changed == 0) throw new BizException(CommonErrorCode.COMMON_4091, "不能移到自身或后代下");
    log(t, actor, "MOVE", "parentId", t.parentId(), parentId);
    return read(id);
  }

  @Transactional
  public TaskDto reopen(String id, int version, String actor) {
    var t = authorize(id, actor, version);
    if (!Set.of("COMPLETED", "CANCELLED").contains(t.status())
        || t.parentId() != null
            && Set.of("COMPLETED", "CANCELLED", "ARCHIVED").contains(read(t.parentId()).status()))
      throw new BizException(CommonErrorCode.COMMON_4091);
    if (Boolean.TRUE.equals(
        db.queryForObject(
            """
 select exists(select 1 from tk_task_dependency d join tk_task u on u.id=d.upstream_task_id
 where d.downstream_task_id=? and d.is_delete=0 and u.is_delete=0 and u.status<>'COMPLETED')
 """,
            Boolean.class,
            id))) throw new BizException(CommonErrorCode.COMMON_4091, "前置依赖未完成");
    db.update(
        """
 update tk_task set status='READY',current_round=current_round+1,stage_index=0,stage_approved=false,
 stage_revision=stage_revision+1,paused=false,paused_at=null,paused_reason=null,status_before_pause=null,
 blocked_reason=null,cancel_reason=null,started_at=null,completed_at=null,version=version+1,update_time=now(),update_by=? where id=?
 """,
        actor,
        id);
    log(t, actor, "REOPEN", "currentRound", t.currentRound(), t.currentRound() + 1);
    events.publishEvent(
        TaskStatusChangedEvent.of(
            id, t.rootId(), t.teamId(), t.conversationId(), t.status(), "READY", "REOPEN", actor));
    return read(id);
  }
}
