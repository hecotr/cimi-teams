package com.cimi.teams.task.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.SubmitAcceptanceCommand;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.task.api.SubmitTaskCommand;
import com.cimi.teams.task.api.TaskCancelledEvent;
import com.cimi.teams.task.api.TaskDeliverySubmitted;
import com.cimi.teams.task.api.TaskSubmitResultDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.ArrayList;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskDeliveries {
  private final TaskApplicationService tasks;
  private final OrgFacade org;
  private final WorkspaceFacade workspace;
  private final ApprovalFacade approvals;
  private final ApplicationEventPublisher events;

  public TaskDeliveries(
      TaskApplicationService tasks,
      OrgFacade org,
      WorkspaceFacade workspace,
      ApprovalFacade approvals,
      ApplicationEventPublisher events) {
    this.tasks = tasks;
    this.org = org;
    this.workspace = workspace;
    this.approvals = approvals;
    this.events = events;
  }

  @Transactional(rollbackFor = Exception.class)
  public TaskSubmitResultDto submit(String taskId, SubmitTaskCommand command) {
    var result = tasks.submitTask(taskId, command);
    var task = result.task();
    for (var id : result.artifactVersionIds()) {
      if (id == null || !workspace.belongsToRoot(id, task.rootId()))
        throw new BizException(CommonErrorCode.COMMON_4000, "成果版本不属于本任务");
    }
    if (!"IN_REVIEW".equals(task.status())) return result;

    var submitter =
        org.findHumanMember(task.teamId(), command.operatorId())
            .filter(m -> "ACTIVE".equals(m.status()) && !"OBSERVER".equals(m.teamRole()))
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030, "无权提交成果"));
    var reviewer =
        task.acceptorMemberId() == null ? task.businessOwnerMemberId() : task.acceptorMemberId();
    var user =
        org.findMemberById(task.teamId(), reviewer)
            .filter(m -> "ACTIVE".equals(m.status()) && !"OBSERVER".equals(m.teamRole()))
            .map(m -> m.userId())
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4000, "请先指定有效的真人验收人"));
    var record =
        approvals.submitAcceptance(
            new SubmitAcceptanceCommand(
                task.teamId(),
                task.teamSessionId(),
                task.id(),
                task.title(),
                "MANUAL",
                ApprovalFacade.TASK_DELIVERY,
                task.currentRound(),
                result.artifactVersionIds(),
                submitter.id(),
                result.note(),
                user,
                null,
                null,
                command.operatorId()));
    return new TaskSubmitResultDto(
        task, result.artifactVersionIds(), result.note(), record.todoId());
  }

  @EventListener
  public void decide(TodoDecidedEvent event) {
    if (!"TASK_ACCEPTANCE".equals(event.kind()) || event.taskId() == null) return;
    var match =
        approvals.listAcceptanceRecords(event.taskId()).stream()
            .filter(r -> ApprovalFacade.TASK_DELIVERY.equals(r.purpose()))
            .filter(r -> r.id().equals(event.targetId()) && event.todoId().equals(r.todoId()))
            .findFirst();
    if (match.isEmpty()) return;
    var record = match.get();
    var task =
        tasks
            .findTaskById(event.taskId())
            .filter(
                t ->
                    t.teamId().equals(event.teamId())
                        && t.currentRound() == record.round()
                        && "IN_REVIEW".equals(t.status()))
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4090, "任务不在本轮验收中"));
    tasks.requireAccess(task.id(), event.decidedBy(), true);
    boolean approved = "APPROVE".equals(event.decision());
    tasks.transitionStatus(
        task.id(),
        approved ? "COMPLETE" : "REWORK",
        event.comment(),
        task.version(),
        event.decidedBy());
    if (approved && task.id().equals(task.rootId()))
      events.publishEvent(new TaskDeliverySubmitted(task.id(), record.artifactVersionIds()));
  }

  @EventListener
  public void cancel(TaskCancelledEvent event) {
    var ids = new ArrayList<>(event.cancelledSubtaskIds());
    ids.add(event.taskId());
    approvals.cancelTaskRequests(event.teamId(), ids, event.operatorId());
  }
}
