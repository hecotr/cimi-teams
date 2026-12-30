package com.cimi.teams.teamhandoff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.teamhandoff.application.TeamHandoffs;
import com.cimi.teams.teamhandoff.application.TeamHandoffs.Respond;
import com.cimi.teams.teamhandoff.domain.HandoffFlow.Action;
import com.cimi.teams.teamhandoff.domain.HandoffFlow.Status;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Offer;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Receipt;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Request;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TeamHandoffsTest {
  private final OrgFacade org = mock(OrgFacade.class);
  private final ProjectFacade projects = mock(ProjectFacade.class);
  private final TaskFacade tasks = mock(TaskFacade.class);
  private final HandoffMapper db = mock(HandoffMapper.class);
  private final TeamHandoffs service = new TeamHandoffs(db, org, projects, tasks);
  private final Offer offer =
      new Offer("offer", "provider", "caller", "code review", "ACTIVE", 1, false);
  private final Request request =
      new Request(
          "request",
          "offer",
          1,
          "private-a",
          "private-b",
          "review",
          "summary",
          "test results",
          null,
          BigDecimal.ZERO,
          Status.ACCEPTED,
          2,
          "u",
          null);

  private void member(String team, String role, String status) {
    var membership =
        new TeamMemberDto(
            "id", team, "HUMAN", "u", null, "member", role, false, null, status, null, null, 1);
    when(org.findHumanMember(team, "u")).thenReturn(Optional.of(membership));
    var summary =
        new TeamSummaryDto(
            team, "project", "name", null, null, "ACTIVE", "u", null, null, null, false, null, 1, 2,
            null, null);
    when(org.requireActiveTeam(team)).thenReturn(summary);
    when(projects.isContributor("project", "u")).thenReturn(true);
  }

  @Test
  void noAccessWithoutBothActiveTeamManagementAndProjectContribution() {
    member("caller", "OWNER", "REMOVED");
    assertThatThrownBy(() -> service.read("u", "caller", "request"))
        .isInstanceOf(BizException.class);
    member("caller", "MEMBER", "ACTIVE");
    assertThatThrownBy(() -> service.read("u", "caller", "request"))
        .isInstanceOf(BizException.class);
    member("caller", "OWNER", "ACTIVE");
    when(projects.isContributor("project", "u")).thenReturn(false);
    assertThatThrownBy(() -> service.list("u", "caller", 0)).isInstanceOf(BizException.class);
    verifyNoInteractions(db, tasks);
  }

  @Test
  void eachSideSeesOnlyItsOwnTaskReference() {
    member("caller", "ADMIN", "ACTIVE");
    member("provider", "OWNER", "ACTIVE");
    member("unrelated", "OWNER", "ACTIVE");
    when(db.offerOf("caller", "request")).thenReturn("offer");
    when(db.offerOf("provider", "request")).thenReturn("offer");
    when(db.offer("offer")).thenReturn(offer);
    when(db.get("request")).thenReturn(request);
    var source = service.read("u", "caller", "request");
    var target = service.read("u", "provider", "request");
    assertThat(source.localTaskId()).isEqualTo("private-a");
    assertThat(source.actions()).containsExactly(Action.CANCEL);
    assertThat(target.localTaskId()).isEqualTo("private-b");
    assertThat(target.actions()).contains(Action.RETURN).doesNotContain(Action.CANCEL);
    assertThatThrownBy(() -> service.read("u", "unrelated", "request"))
        .isInstanceOf(BizException.class);
    verifyNoInteractions(tasks);
  }

  @Test
  void lostResponseCannotDuplicateTheProviderTask() {
    member("provider", "OWNER", "ACTIVE");
    when(db.offerOf("provider", "request")).thenReturn("offer");
    when(db.lock("offer")).thenReturn(offer);
    when(db.get("request")).thenReturn(request);
    when(db.history("request"))
        .thenReturn(List.of(new Receipt("request", 2, "provider", "ACCEPT", "ok", "u", null)));
    assertThat(
            service
                .respond("u", "provider", "request", new Respond(1, Action.ACCEPT, "ok"))
                .localTaskId())
        .isEqualTo("private-b");
    assertThatThrownBy(
            () ->
                service.respond(
                    "u", "provider", "request", new Respond(1, Action.ACCEPT, "changed")))
        .isInstanceOf(BizException.class);
    verifyNoInteractions(tasks);
  }
}
