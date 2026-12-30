package com.cimi.teams.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.cimi.teams.approval.api.AcceptanceRecordDto;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.SubmitAcceptanceCommand;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.task.api.SubmitTaskCommand;
import com.cimi.teams.task.api.TaskDeliverySubmitted;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskSubmitResultDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class TaskDeliveriesTest {
  private final TaskApplicationService tasks = mock(TaskApplicationService.class);
  private final OrgFacade org = mock(OrgFacade.class);
  private final WorkspaceFacade workspace = mock(WorkspaceFacade.class);
  private final ApprovalFacade approvals = mock(ApprovalFacade.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final TaskDeliveries deliveries =
      new TaskDeliveries(tasks, org, workspace, approvals, events);
  private final List<String> versions = List.of("v2", "test-v1");

  private TaskDto task() {
    var task = mock(TaskDto.class);
    when(task.id()).thenReturn("task");
    when(task.rootId()).thenReturn("task");
    when(task.teamId()).thenReturn("team");
    when(task.acceptorMemberId()).thenReturn("reviewer");
    when(task.status()).thenReturn("IN_REVIEW");
    when(task.currentRound()).thenReturn(2);
    when(task.version()).thenReturn(4);
    return task;
  }

  private AcceptanceRecordDto acceptance(String purpose) {
    var record = mock(AcceptanceRecordDto.class);
    when(record.purpose()).thenReturn(purpose);
    when(record.id()).thenReturn("record");
    when(record.todoId()).thenReturn("todo");
    when(record.round()).thenReturn(2);
    when(record.artifactVersionIds()).thenReturn(versions);
    return record;
  }

  @Test
  void onlySubmitsVersionsFromTheCurrentRootAndResolvesTheHumanAcceptor() {
    var task = task();
    var command = new SubmitTaskCommand(versions, "ready", 3, "sender");
    when(tasks.submitTask("task", command))
        .thenReturn(new TaskSubmitResultDto(task, versions, "ready", null));
    when(workspace.belongsToRoot("v2", "task")).thenReturn(true);
    assertThatThrownBy(() -> deliveries.submit("task", command)).isInstanceOf(BizException.class);
    verifyNoInteractions(approvals);
    when(workspace.belongsToRoot("test-v1", "task")).thenReturn(true);
    var author =
        new TeamMemberDto(
            "author", "team", "HUMAN", "sender", null, "Author", "MEMBER", false, null, "ACTIVE",
            null, null, 0);
    var reviewer =
        new TeamMemberDto(
            "reviewer",
            "team",
            "HUMAN",
            "review-user",
            null,
            "Reviewer",
            "OWNER",
            false,
            null,
            "ACTIVE",
            null,
            null,
            0);
    when(org.findHumanMember("team", "sender")).thenReturn(Optional.of(author));
    when(org.findMemberById("team", "reviewer")).thenReturn(Optional.of(reviewer));
    var record = acceptance("TASK_DELIVERY");
    when(approvals.submitAcceptance(any())).thenReturn(record);
    assertThat(deliveries.submit("task", command).todoId()).isEqualTo("todo");
    var sent = ArgumentCaptor.forClass(SubmitAcceptanceCommand.class);
    verify(approvals).submitAcceptance(sent.capture());
    assertThat(sent.getValue().artifactVersionIds()).containsExactly("v2", "test-v1");
    assertThat(sent.getValue().round()).isEqualTo(2);
    assertThat(sent.getValue().acceptorUserId()).isEqualTo("review-user");
    assertThat(sent.getValue().submittedByMemberId()).isEqualTo("author");
  }

  private TodoDecidedEvent decision(String decision) {
    return TodoDecidedEvent.of(
        "todo",
        "TASK_ACCEPTANCE",
        "team",
        "task",
        null,
        "ACCEPTANCE_RECORD",
        "record",
        decision,
        "comment",
        "reviewer",
        "WORKBENCH",
        false,
        null);
  }

  @Test
  void verificationAndStaleRoundsCannotCompleteTheTask() {
    var verification = acceptance("VERIFICATION");
    when(approvals.listAcceptanceRecords("task")).thenReturn(List.of(verification));
    deliveries.decide(decision("APPROVE"));
    verifyNoInteractions(tasks);
    var submission = acceptance("TASK_DELIVERY");
    when(approvals.listAcceptanceRecords("task")).thenReturn(List.of(submission));
    var stale = task();
    when(stale.currentRound()).thenReturn(3);
    when(tasks.findTaskById("task")).thenReturn(Optional.of(stale));
    assertThatThrownBy(() -> deliveries.decide(decision("APPROVE")))
        .isInstanceOf(BizException.class);
    verifyNoInteractions(events);
  }

  @Test
  void decisionControlsReworkAndPublishesTheExactAcceptedVersions() {
    var submission = acceptance("TASK_DELIVERY");
    var task = task();
    when(approvals.listAcceptanceRecords("task")).thenReturn(List.of(submission));
    when(tasks.findTaskById("task")).thenReturn(Optional.of(task));
    deliveries.decide(decision("REJECT"));
    verify(tasks).transitionStatus("task", "REWORK", "comment", 4, "reviewer");
    verifyNoInteractions(events);
    deliveries.decide(decision("APPROVE"));
    verify(tasks).transitionStatus("task", "COMPLETE", "comment", 4, "reviewer");
    verify(events).publishEvent(new TaskDeliverySubmitted("task", versions));
  }
}
