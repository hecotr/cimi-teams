package com.cimi.teams.teamhandoff.application;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberRemovedEvent;
import com.cimi.teams.task.api.TaskArchivedEvent;
import com.cimi.teams.task.api.TaskCancelledEvent;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.teamhandoff.infrastructure.AssistanceMapper;
import com.cimi.teams.teamhandoff.infrastructure.AssistanceMapper.Row;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskAssistance {
  private final AssistanceMapper db;
  private final TeamHandoffs handoffs;
  private final OrgFacade org;
  private final ProjectFacade projects;
  private final TaskFacade tasks;
  private final IamFacade iam;

  public TaskAssistance(
      AssistanceMapper db,
      TeamHandoffs handoffs,
      OrgFacade org,
      ProjectFacade projects,
      TaskFacade tasks,
      IamFacade iam) {
    this.db = db;
    this.handoffs = handoffs;
    this.org = org;
    this.projects = projects;
    this.tasks = tasks;
    this.iam = iam;
  }

  public record Invite(
      @NotBlank @Size(max = 64) String recipientId,
      @NotBlank @Size(max = 64) String clientKey,
      @NotBlank @Size(max = 256) String duty,
      @NotBlank @Size(max = 4000) String excerpt) {}

  public enum Action {
    ACCEPT,
    DECLINE,
    RETURN,
    END
  }

  public record Decision(
      @NotNull @Min(1) Integer version, @NotNull Action action, @Size(max = 4000) String reply) {}

  // Never return internal task IDs, task fields, membership or conversation references to helpers.
  public record View(
      String id,
      String recipientId,
      String duty,
      String excerpt,
      String status,
      String reply,
      int version,
      String createBy,
      LocalDateTime createTime,
      LocalDateTime acceptedAt,
      LocalDateTime returnedAt,
      LocalDateTime updateTime) {
    static View of(Row row) {
      return new View(
          row.id(),
          row.recipientId(),
          row.duty(),
          row.excerpt(),
          row.status(),
          row.reply(),
          row.version(),
          row.createBy(),
          row.createTime(),
          row.acceptedAt(),
          row.returnedAt(),
          row.updateTime());
    }
  }

  private BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "无权访问该协助邀请");
  }

  private BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "邀请或任务状态已变化，请刷新后核对");
  }

  private boolean available(TaskDto task) {
    return !task.archived()
        && !task.paused()
        && task.parentId() == null
        && Set.of("READY", "IN_PROGRESS", "BLOCKED").contains(task.status());
  }

  private void recipient(String actor, String project) {
    if (!projects.isContributor(project, actor)) throw denied();
    projects.requireActiveProject(project);
  }

  private boolean active(Row row) {
    return org.findTeamById(row.teamId())
            .filter(
                team ->
                    "ACTIVE".equals(team.status())
                        && team.projectId().equals(row.projectId())
                        && team.directAgentId() == null)
            .isPresent()
        && tasks
            .findTaskById(row.taskId())
            .filter(task -> row.teamId().equals(task.teamId()) && available(task))
            .isPresent();
  }

  public List<View> incoming(String actor, String project) {
    recipient(actor, project);
    return db.incoming(project, actor).stream().filter(this::active).map(View::of).toList();
  }

  public List<View> sent(String actor, String team, String task) {
    handoffs.manager(actor, team);
    return db.sent(team, task).stream().map(View::of).toList();
  }

  @Transactional
  public View invite(String actor, String team, String task, Invite input) {
    var owner = handoffs.manager(actor, team);
    if (actor.equals(input.recipientId())
        || !projects.isContributor(owner.projectId(), input.recipientId())) throw denied();
    iam.requireActiveUser(input.recipientId());
    var source =
        tasks.findTaskById(task).filter(t -> team.equals(t.teamId())).orElseThrow(this::denied);
    if (!available(source)) throw conflict();
    String id = IdGenerator.nextId();
    if (db.invite(
            id,
            owner.projectId(),
            team,
            task,
            input.recipientId(),
            input.clientKey(),
            input.duty(),
            input.excerpt(),
            actor)
        == 1) return View.of(db.get(id));
    var previous = db.previous(task, actor, input.clientKey());
    if (previous == null
        || !previous.recipientId().equals(input.recipientId())
        || !previous.excerpt().equals(input.excerpt())
        || !previous.duty().equals(input.duty())) throw conflict();
    return View.of(previous);
  }

  @Transactional
  public View reply(String actor, String project, String id, Decision input) {
    recipient(actor, project);
    var row = db.get(id);
    if (row == null || !actor.equals(row.recipientId()) || !project.equals(row.projectId()))
      throw denied();
    if (!active(row)) throw conflict();
    String next =
        switch (input.action()) {
          case ACCEPT -> "ACCEPTED";
          case DECLINE -> "DECLINED";
          case RETURN -> "RETURNED";
          case END -> throw denied();
        };
    if (input.action() != Action.ACCEPT && (input.reply() == null || input.reply().isBlank()))
      throw new BizException(CommonErrorCode.COMMON_4000, "请填写回复或原因");
    if (!(input.action() == Action.RETURN ? "ACCEPTED" : "PENDING").equals(row.status()))
      throw conflict();
    return decide(row, actor, input, next, input.action() == Action.ACCEPT ? null : input.reply());
  }

  @Transactional
  public View end(String actor, String team, String task, String id, Decision input) {
    handoffs.manager(actor, team);
    var row = db.get(id);
    if (row == null
        || !team.equals(row.teamId())
        || !task.equals(row.taskId())
        || input.action() != Action.END) throw denied();
    if (!Set.of("PENDING", "ACCEPTED", "RETURNED").contains(row.status())) throw conflict();
    return decide(row, actor, input, "ENDED", null);
  }

  private View decide(Row row, String actor, Decision input, String next, String note) {
    if (row.version() != input.version()
        || db.decide(row.id(), input.version(), next, note, actor) != 1) throw conflict();
    return View.of(db.get(row.id()));
  }

  @EventListener
  public void removed(ProjectMemberRemovedEvent event) {
    db.removeMember(event.projectId(), event.removedUserId(), event.operatorUserId());
  }

  @EventListener
  public void closed(TaskStatusChangedEvent event) {
    if ("COMPLETED".equals(event.toStatus()) && event.taskId().equals(event.rootId()))
      db.endTask(event.taskId(), event.operatorId());
  }

  @EventListener
  public void cancelled(TaskCancelledEvent event) {
    db.endTask(event.taskId(), event.operatorId());
  }

  @EventListener
  public void archived(TaskArchivedEvent event) {
    db.endTask(event.taskId(), event.operatorId());
  }
}
