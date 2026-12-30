package com.cimi.teams.task.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.task.api.CreateSubtaskCommand;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class TaskExecutionPlans {
  public record Node(
      String key,
      String title,
      String criteria,
      String assigneeMemberId,
      List<String> dependencies,
      String coordination) {}

  public record Proposal(
      int version, String level, String scope, String reason, List<Node> nodes, boolean submit) {}

  public record Plan(String requester, Proposal proposal, HumanTodoDto approval) {}

  private final TaskApplicationService tasks;
  private final ApprovalFacade approvals;
  private final OrgFacade org;
  private final JdbcTemplate db;
  private final ObjectMapper json;

  public TaskExecutionPlans(
      TaskApplicationService tasks,
      ApprovalFacade approvals,
      OrgFacade org,
      JdbcTemplate db,
      ObjectMapper json) {
    this.tasks = tasks;
    this.approvals = approvals;
    this.org = org;
    this.db = db;
    this.json = json;
  }

  private static BizException outdated() {
    return new BizException(CommonErrorCode.COMMON_4090, "任务或执行计划已改变，请刷新后核对");
  }

  private Plan stored(String task) {
    return db
        .query(
            "select create_by,proposal,todo_id from tk_execution_plan where id=?",
            (row, index) -> {
              String todoId = row.getString("todo_id");
              return new Plan(
                  row.getString("create_by"),
                  json.readValue(row.getString("proposal"), Proposal.class),
                  todoId == null
                      ? null
                      : approvals.findTodoById(todoId).orElseThrow(TaskExecutionPlans::outdated));
            },
            task)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public Plan view(String task, String user) {
    tasks.requireAccess(task, user, false);
    return stored(task);
  }

  @Transactional
  public Plan propose(String id, String actor, Proposal proposal) {
    var access = tasks.requireAccess(id, actor, true);
    db.queryForObject("select id from tk_task where id=? for update", String.class, id);
    var task = tasks.findTaskById(id).orElseThrow(TaskExecutionPlans::outdated);
    if (!"READY".equals(task.status())
        || !id.equals(access.rootId())
        || task.version() != proposal.version()) throw outdated();
    var author =
        org.findHumanMember(task.teamId(), actor).orElseThrow(TaskExecutionPlans::outdated);
    if (!author.id().equals(task.creatorMemberId()))
      throw new BizException(CommonErrorCode.COMMON_4030, "只能由发起人提交执行计划");
    if (!("A3".equals(proposal.level()) || "A4".equals(proposal.level()))
        || proposal.nodes() == null
        || proposal.nodes().isEmpty()
        || proposal.nodes().size() > 100
        || proposal.scope() == null
        || proposal.reason() == null)
      throw new BizException(CommonErrorCode.COMMON_4000, "请检查授权等级和工作项");
    var previous = stored(id);
    if (previous != null
        && previous.approval() != null
        && "OPEN".equals(previous.approval().status())) {
      if (previous.proposal().equals(proposal)) return previous;
      throw outdated();
    }
    Set<String> keys = new LinkedHashSet<>();
    for (var node : proposal.nodes()) {
      if (node == null
          || node.key() == null
          || node.key().isBlank()
          || node.title() == null
          || node.title().isBlank()
          || node.dependencies() == null
          || !keys.containsAll(node.dependencies())
          || !keys.add(node.key()))
        throw new BizException(CommonErrorCode.COMMON_4000, "工作项重复或依赖顺序无效");
      tasks.coordination(task.teamId(), node.coordination());
      if (node.assigneeMemberId() != null
          && org.findMemberById(task.teamId(), node.assigneeMemberId())
              .filter(m -> "ACTIVE".equals(m.status()))
              .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4000, "计划包含无效执行人");
    }
    HumanTodoDto todo = null;
    if (proposal.submit()) {
      String assignee =
          org.findMemberById(task.teamId(), task.businessOwnerMemberId())
              .filter(m -> "ACTIVE".equals(m.status()) && !"OBSERVER".equals(m.teamRole()))
              .map(m -> m.userId())
              .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4000, "请指定真人负责人"));
      var content =
          json.writeValueAsString(
              Map.of(
                  "action",
                  proposal.level(),
                  "scope",
                  proposal.scope(),
                  "reason",
                  proposal.reason()));
      todo =
          approvals.createTodo(
              new CreateHumanTodoCommand(
                  "GENERAL_APPROVAL",
                  "执行授权 · " + task.title(),
                  content,
                  task.teamId(),
                  task.teamSessionId(),
                  id,
                  "TASK",
                  id,
                  task.version(),
                  author.id(),
                  null,
                  assignee,
                  null,
                  null,
                  null,
                  actor));
    }
    db.update(
        """
       insert into tk_execution_plan(id,task_version,proposal,todo_id,create_by,update_by)
       values (?,?,cast(? as jsonb),?,?,?)
       on conflict (id) do update set task_version=excluded.task_version,proposal=excluded.proposal,
       todo_id=excluded.todo_id,update_by=excluded.update_by,update_time=now()
       """,
        id,
        task.version(),
        json.writeValueAsString(proposal),
        todo == null ? null : todo.id(),
        actor,
        actor);
    return new Plan(actor, proposal, todo);
  }

  @EventListener
  public void guardStart(TaskStatusChangedEvent event) {
    if (!"TASK_STARTED".equals(event.reason()) || !event.taskId().equals(event.rootId())) return;
    var plan = stored(event.taskId());
    if (plan != null && (plan.approval() == null || !"APPROVE".equals(plan.approval().decision())))
      throw new BizException(CommonErrorCode.COMMON_4090, "执行计划尚未批准");
  }

  @EventListener
  @Transactional
  public void dispatch(TodoDecidedEvent event) {
    if (!"GENERAL_APPROVAL".equals(event.kind())
        || !"APPROVE".equals(event.decision())
        || event.taskId() == null) return;
    var plan = stored(event.taskId());
    if (plan == null || plan.approval() == null || !event.todoId().equals(plan.approval().id()))
      return;
    var proposal = plan.proposal();
    var id = event.taskId();
    tasks.requireAccess(id, event.decidedBy(), true);
    tasks.requireAccess(id, plan.requester(), true);
    tasks.startTask(id, proposal.version(), event.decidedBy());
    var ids = new HashMap<String, String>();
    for (var node : proposal.nodes()) {
      var child =
          tasks.createSubtask(
              id,
              new CreateSubtaskCommand(
                  node.title(),
                  "",
                  node.criteria(),
                  node.assigneeMemberId(),
                  null,
                  "SELF",
                  null,
                  null,
                  node.dependencies().stream().map(ids::get).toList(),
                  plan.requester(),
                  node.coordination()));
      ids.put(node.key(), child.id());
    }
  }
}
