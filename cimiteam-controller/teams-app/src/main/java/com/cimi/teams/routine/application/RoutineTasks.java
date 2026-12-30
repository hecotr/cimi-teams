package com.cimi.teams.routine.application;

import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.routine.application.Routines.Rule;
import com.cimi.teams.routine.application.Routines.Run;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class RoutineTasks {
  private final IamFacade accounts;
  private final ProjectFacade projects;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final ImFacade im;
  private final BudgetFacade budgets;

  RoutineTasks(
      IamFacade accounts,
      ProjectFacade projects,
      OrgFacade org,
      TaskFacade tasks,
      ImFacade im,
      BudgetFacade budgets) {
    this.accounts = accounts;
    this.projects = projects;
    this.org = org;
    this.tasks = tasks;
    this.im = im;
    this.budgets = budgets;
  }

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "规则创建者或执行者无有效授权");
  }

  void access(String project, String owner, boolean write) {
    accounts.requireActiveUser(owner);
    if (write) projects.requireActiveProject(project);
    if (!(write
        ? projects.isContributor(project, owner)
        : projects.isProjectMember(project, owner))) throw denied();
  }

  record Members(String human, String agent) {}

  Members authorize(String project, String owner, RoutineSpec spec) {
    access(project, owner, true);
    if (!project.equals(org.requireActiveTeam(spec.teamId()).projectId())) throw denied();
    var member =
        org.findHumanMember(spec.teamId(), owner)
            .filter(m -> "ACTIVE".equals(m.status()) && !"OBSERVER".equals(m.teamRole()))
            .orElseThrow(RoutineTasks::denied);
    var assignee =
        (spec.agentMemberId() == null
                ? org.findLeaderMember(spec.teamId())
                : org.findMemberById(spec.teamId(), spec.agentMemberId()))
            .filter(m -> "AGENT".equals(m.memberType()) && "ACTIVE".equals(m.status()))
            .map(TeamMemberDto::id)
            .orElseThrow(RoutineTasks::denied);
    if ("续办已有任务".equals(spec.action())) continuing(spec, owner);
    if ("依赖".equals(spec.trigger())) visible(spec, owner, spec.condition());
    return new Members(member.id(), assignee);
  }

  private TaskDto visible(RoutineSpec spec, String owner, String id) {
    return tasks
        .findTaskById(id)
        .filter(
            t ->
                spec.teamId().equals(t.teamId())
                    && !t.archived()
                    && t.conversationId() != null
                    && im.visibleConversation(t.conversationId(), owner).isPresent())
        .orElseThrow(RoutineTasks::denied);
  }

  private TaskDto continuing(RoutineSpec spec, String owner) {
    TaskDto task = visible(spec, owner, spec.continueId());
    if (task.paused()
        || Set.of("PAUSED", "FAILED", "COMPLETED", "CANCELLED", "ARCHIVED").contains(task.status()))
      throw RoutineSpec.invalid("续办任务已结束、已暂停或等待失败核对");
    return task;
  }

  String dependency(Rule rule) {
    TaskDto task = visible(rule.spec(), rule.owner(), rule.spec().condition());
    if (!"COMPLETED".equals(task.status())) throw RoutineSpec.invalid("上游任务尚未完成");
    return task.id() + "@" + task.version();
  }

  String closed(String id) {
    return tasks
        .findTaskById(id)
        .map(
            t ->
                switch (t.status()) {
                  case "CANCELLED" -> "已取消";
                  case "COMPLETED", "ARCHIVED" -> "已完成";
                  default -> "";
                })
        .orElse("已取消");
  }

  String dispatch(Rule rule, Run run, Members members) {
    var spec = rule.spec();
    if (!"创建独立任务".equals(spec.action()) && !"续办已有任务".equals(spec.action())) return null;
    TaskDto existing = "续办已有任务".equals(spec.action()) ? continuing(spec, rule.owner()) : null;
    if (budgets.schedulingBlocked(spec.teamId(), existing == null ? null : existing.rootId()))
      throw new BizException(CommonErrorCode.COMMON_4090, "预算已达上限，停止运行");
    String text =
        "自动化凭据 "
            + run.id()
            + " · "
            + spec.auth()
            + " · 预算 "
            + spec.budget()
            + " 点"
            + (spec.ref() == null || spec.ref().isBlank() ? "" : "\n引用 " + spec.ref())
            + "\n"
            + spec.goal();
    if (existing != null) {
      im.sendMessage(
          new SendMessageCommand(
              existing.conversationId(),
              run.id(),
              members.human(),
              "HUMAN",
              "TEXT",
              "NORMAL",
              Map.of("text", text),
              text,
              List.of(),
              null,
              null,
              "ROUTINE",
              run.id(),
              0,
              null,
              null,
              null,
              false));
      return existing.id();
    }
    String suffix =
        run.event().isBlank() || run.event().length() > 96 ? run.id().substring(0, 8) : run.event();
    return tasks
        .createTask(
            new CreateTaskCommand(
                spec.teamId(),
                null,
                spec.title() + " · " + suffix,
                text,
                spec.goal(),
                members.human(),
                members.agent(),
                members.human(),
                "MANUAL",
                "MEDIUM",
                null,
                true,
                rule.owner()))
        .id();
  }

  void cancel(Rule rule, Run run) {
    if ("创建独立任务".equals(run.action()) && run.taskId() != null) {
      var task = tasks.findTaskById(run.taskId()).orElseThrow(RoutineTasks::denied);
      if (!closed(task.id()).isEmpty()) throw RoutineStore.conflict();
      var member =
          org.findHumanMember(task.teamId(), rule.owner()).orElseThrow(RoutineTasks::denied);
      if (!"ACTIVE".equals(member.status()) || !member.id().equals(task.businessOwnerMemberId()))
        throw denied();
      tasks.cancelTask(task.id(), "自动化创建者取消本次运行", task.version(), rule.owner());
    }
  }
}
