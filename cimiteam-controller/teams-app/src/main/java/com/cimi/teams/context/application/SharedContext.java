package com.cimi.teams.context.application;

import com.cimi.teams.context.api.ContextFacade;
import com.cimi.teams.context.api.ContextItemDto;
import com.cimi.teams.context.domain.ContextPolicy;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.TaskFacade;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SharedContext {
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final ContextFacade context;
  private final JdbcTemplate db;

  public SharedContext(OrgFacade org, TaskFacade tasks, ContextFacade context, JdbcTemplate db) {
    this.org = org;
    this.tasks = tasks;
    this.context = context;
    this.db = db;
  }

  public record Entry(String title, String content, String refType, String refId) {}

  private record Scope(String type, String id) {}

  private Scope scope(String team, String task, String actor, boolean edit) {
    var owner = org.findTeamById(team).filter(t -> actor.equals(t.ownerUserId())).isPresent();
    if (!owner
        && (edit
            || org.findHumanMember(team, actor).filter(m -> "ACTIVE".equals(m.status())).isEmpty()))
      throw new BizException(CommonErrorCode.COMMON_4030, "无权访问该团队上下文");
    if (task == null) return new Scope("TEAM", team);
    if (tasks.findTaskById(task).filter(t -> team.equals(t.teamId())).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4040, "团队任务不存在");
    return new Scope("TASK", task);
  }

  private String validate(String team, String task, Entry entry) {
    if (entry.refType() == null && entry.refId() == null && task == null) return "MEMORY";
    if (entry.refType() == null
        || !Set.of("MEMORY", "DOCUMENT", "KNOWLEDGE_BASE").contains(entry.refType())
        || entry.refId() == null
        || entry.refId().isBlank()
        || entry.refId().length() > 64)
      throw new BizException(CommonErrorCode.COMMON_4000, "请提供有效的资源类型与 ID");
    if ("MEMORY".equals(entry.refType())
        && db.queryForList(
"""
select id from ctx_item where id=? and scope_type='TEAM' and scope_id=? and item_type='MEMORY' and is_delete=0 for share
""",
                String.class,
                entry.refId(),
                team)
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4040, "团队记忆不存在");
    return "RESOURCE";
  }

  public List<ContextItemDto> list(String team, String task, String actor) {
    var scope = scope(team, task, actor, false);
    return context.listContextItems(scope.type(), scope.id()).stream()
        .filter(i -> "MEMORY".equals(i.itemType()) || "RESOURCE".equals(i.itemType()))
        .toList();
  }

  @Transactional(rollbackFor = Exception.class)
  public ContextItemDto create(String team, String task, Entry entry, String actor) {
    var scope = scope(team, task, actor, true);
    String type = validate(team, task, entry);
    String id = IdGenerator.nextId();
    db.update(
"""
insert into ctx_item(id,scope_type,scope_id,item_type,title,content,ref_type,ref_id,create_by,update_by)
values(?,?,?,?,?,?,?,?,?,?)
""",
        id,
        scope.type(),
        scope.id(),
        type,
        ContextPolicy.validateTitle(entry.title()),
        ContextPolicy.validateContent(entry.content()),
        entry.refType(),
        entry.refId(),
        actor,
        actor);
    return get(scope, id);
  }

  private ContextItemDto get(Scope scope, String id) {
    return context.listContextItems(scope.type(), scope.id()).stream()
        .filter(i -> id.equals(i.id()))
        .findFirst()
        .orElseThrow();
  }

  @Transactional(rollbackFor = Exception.class)
  public ContextItemDto update(
      String team, String task, String id, int version, Entry entry, String actor) {
    var scope = scope(team, task, actor, true);
    var type = validate(team, task, entry);
    if (db.update(
"""
update ctx_item set title=?,content=?,ref_type=?,ref_id=?,version=version+1,update_by=?,update_time=now()
where id=? and scope_type=? and scope_id=? and item_type=? and version=? and is_delete=0
""",
            ContextPolicy.validateTitle(entry.title()),
            ContextPolicy.validateContent(entry.content()),
            entry.refType(),
            entry.refId(),
            actor,
            id,
            scope.type(),
            scope.id(),
            type,
            version)
        != 1) throw conflict();
    return get(scope, id);
  }

  private BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "上下文条目已变更或不存在");
  }

  @Transactional(rollbackFor = Exception.class)
  public void remove(String team, String task, String id, int version, String actor) {
    var scope = scope(team, task, actor, true);
    if (db.update(
"""
update ctx_item set is_delete=1,version=version+1,update_by=?,update_time=now()
where id=? and scope_type=? and scope_id=? and version=? and item_type in ('RESOURCE','MEMORY') and is_delete=0
""",
            actor,
            id,
            scope.type(),
            scope.id(),
            version)
        != 1) throw conflict();
    if (Boolean.TRUE.equals(
        db.queryForObject(
            "select exists(select 1 from ctx_item where ref_type='MEMORY' and ref_id=? and is_delete=0)",
            Boolean.class,
            id))) throw new BizException(CommonErrorCode.COMMON_4090, "请先移除记忆引用");
  }
}
