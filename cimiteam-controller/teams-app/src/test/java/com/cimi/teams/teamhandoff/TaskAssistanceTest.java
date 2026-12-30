package com.cimi.teams.teamhandoff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberRemovedEvent;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.teamhandoff.application.TaskAssistance;
import com.cimi.teams.teamhandoff.application.TaskAssistance.Action;
import com.cimi.teams.teamhandoff.application.TaskAssistance.Decision;
import com.cimi.teams.teamhandoff.application.TeamHandoffs;
import com.cimi.teams.teamhandoff.infrastructure.AssistanceMapper;
import com.cimi.teams.teamhandoff.infrastructure.AssistanceMapper.Row;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TaskAssistanceTest {
  private final AssistanceMapper db = mock(AssistanceMapper.class);
  private final OrgFacade org = mock(OrgFacade.class);
  private final ProjectFacade projects = mock(ProjectFacade.class);
  private final TaskFacade tasks = mock(TaskFacade.class);
  private final TaskAssistance service =
      new TaskAssistance(db, mock(TeamHandoffs.class), org, projects, tasks, mock(IamFacade.class));
  private final Row pending =
      new Row(
          "request",
          "work",
          "private-team",
          "private-task",
          "helper",
          "review",
          "shared excerpt",
          "PENDING",
          null,
          1,
          "owner",
          null,
          null,
          null,
          null);

  @Test
  void onlyTheNamedRecipientMayAccept() {
    when(projects.isContributor("work", "owner")).thenReturn(true);
    when(db.get("request")).thenReturn(pending);
    assertThatThrownBy(
            () -> service.reply("owner", "work", "request", new Decision(1, Action.ACCEPT, null)))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> service.incoming("guest", "work")).isInstanceOf(BizException.class);
    verifyNoInteractions(org, tasks);
  }

  @Test
  void helpersSeeOnlyExplicitlySharedFieldsUntilWorkStops() {
    var team = mock(TeamSummaryDto.class);
    var task = mock(TaskDto.class);
    when(team.status()).thenReturn("ACTIVE");
    when(team.projectId()).thenReturn("work");
    when(org.findTeamById("private-team")).thenReturn(Optional.of(team));
    when(task.teamId()).thenReturn("private-team");
    when(task.status()).thenReturn("IN_PROGRESS");
    when(tasks.findTaskById("private-task")).thenReturn(Optional.of(task));
    when(projects.isContributor("work", "helper")).thenReturn(true);
    when(db.incoming("work", "helper")).thenReturn(List.of(pending));
    when(db.get("request")).thenReturn(pending);
    var visible = service.incoming("helper", "work");
    assertThat(visible).hasSize(1);
    assertThat(visible.get(0).excerpt()).isEqualTo("shared excerpt");
    assertThat(visible.get(0).toString()).doesNotContain("private-team", "private-task");
    assertThatThrownBy(
            () ->
                service.reply("helper", "work", "request", new Decision(1, Action.RETURN, "early")))
        .isInstanceOf(BizException.class);
    when(task.status()).thenReturn("COMPLETED");
    assertThat(service.incoming("helper", "work")).isEmpty();
    assertThatThrownBy(
            () -> service.reply("helper", "work", "request", new Decision(1, Action.ACCEPT, null)))
        .isInstanceOf(BizException.class);
  }

  @Test
  void completedRootAndRemovedHelperLoseAccess() {
    service.closed(
        TaskStatusChangedEvent.of(
            "task", "task", "team", "thread", "IN_PROGRESS", "COMPLETED", "done", "owner"));
    verify(db).endTask("task", "owner");
    service.removed(ProjectMemberRemovedEvent.of("work", "helper", "owner"));
    verify(db).removeMember("work", "helper", "owner");
  }
}
