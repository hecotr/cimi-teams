package com.cimi.teams.mailbox.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.BudgetFacade.Consumption;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.mailbox.application.WorkspaceDispatch.Limits;
import com.cimi.teams.mailbox.application.WorkspaceDispatch.Usage;
import com.cimi.teams.mailbox.infrastructure.MailboxItemEntity;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.session.api.TeamSessionDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

class WorkspaceDispatchTest {
  @Test
  void isolatePausedAndBlockedSiblingsAndKeepTaskContextAndBudget() {
    var db = mock(JdbcTemplate.class);
    var org = mock(OrgFacade.class);
    var projects = mock(ProjectFacade.class);
    var tasks = mock(TaskFacade.class);
    var budget = mock(BudgetFacade.class);
    var dispatch = new WorkspaceDispatch(db, org, projects, tasks, budget, null, null, null, null);
    var now = LocalDateTime.of(2028, 2, 29, 23, 59);
    var team = mock(TeamSummaryDto.class);
    when(team.status()).thenReturn("ACTIVE");
    when(team.projectId()).thenReturn("project");
    when(org.findTeamById("team")).thenReturn(Optional.of(team));
    var project = mock(ProjectSummaryDto.class);
    when(project.status()).thenReturn("ACTIVE");
    when(projects.findById("project")).thenReturn(Optional.of(project));
    var member = mock(TeamMemberDto.class);
    when(member.status()).thenReturn("ACTIVE");
    when(org.findMemberById("team", "bot")).thenReturn(Optional.of(member));
    var session = mock(TeamSessionDto.class);
    when(session.status()).thenReturn("ACTIVE");
    var root = mock(TaskDto.class);
    when(root.status()).thenReturn("IN_PROGRESS");
    when(root.teamId()).thenReturn("team");
    when(tasks.findTaskById("root")).thenReturn(Optional.of(root));
    var blocked = queued(tasks, "dependent", "BLOCKED");
    var paused = queued(tasks, "paused", "PAUSED");
    var a = queued(tasks, "first", "READY");
    var b = queued(tasks, "second", "READY");
    var supplement = queued(tasks, "first", "READY");
    supplement.setId("supplement");
    var batch = List.of(blocked, a, paused, supplement, b);
    when(budget.schedulingBlocked("team", "root")).thenReturn(true, false);
    assertThat(dispatch.admit("team", session, "root", batch, now))
        .isEqualTo(WorkspaceDispatch.Admission.WAIT);
    var admitted = dispatch.admit("team", session, "root", batch, now);
    assertThat(admitted.items()).containsExactly(a, supplement);
    assertThat(admitted.scanNext()).isFalse();
    verifyWait(db, now, "dependent", "TASK_BLOCKED", 2);
    verifyWait(db, now, "paused", "TASK_PAUSED", 2);
    verifyWait(db, now, "first", "TEAM_BUDGET", 1);
    verifyWait(db, now, "second", "QUEUE_ORDER", 1);
    assertThat(dispatch.admit("team", session, "root", List.of(blocked, paused), now))
        .isEqualTo(WorkspaceDispatch.Admission.SKIP_PAGE);
    when(member.status()).thenReturn("PAUSED");
    assertThat(dispatch.admit("team", session, "root", List.of(a), now))
        .isEqualTo(WorkspaceDispatch.Admission.WAIT);
    verifyWait(db, now, "first", "ACCESS_CHANGED", 1);
  }

  private static MailboxItemEntity queued(TaskFacade tasks, String id, String status) {
    var task = mock(TaskDto.class);
    when(task.teamId()).thenReturn("team");
    when(task.status()).thenReturn(status);
    when(task.assigneeMemberId()).thenReturn("bot");
    when(tasks.findTaskById(id)).thenReturn(Optional.of(task));
    var item = new MailboxItemEntity();
    item.setId(id);
    item.setTaskId(id);
    item.setMergeable(true);
    item.setTeamMemberId("bot");
    item.setTriggerType("TASK_ASSIGNED");
    return item;
  }

  private static void verifyWait(
      JdbcTemplate db, LocalDateTime now, String item, String reason, int count) {
    verify(db, times(count))
        .update(
            contains("queued_at=coalesce"),
            eq("project"),
            eq("team"),
            eq(reason),
            eq(now),
            eq(now),
            eq(item),
            eq(reason));
  }

  @Test
  void recordFirstTeamWaitPerItemEvenWhenABatchIsRetried() {
    var db = mock(JdbcTemplate.class);
    var guard = mock(GuardFacade.class);
    var dispatch = new WorkspaceDispatch(db, null, null, null, null, null, null, null, guard);
    var now = LocalDateTime.of(2028, 2, 29, 23, 59);
    var first = new MailboxItemEntity();
    first.setId("first");
    first.setTeamSessionId("session");
    var second = new MailboxItemEntity();
    second.setId("second");
    second.setTeamSessionId("session");
    when(db.update(contains("not concurrency_guarded"), eq("first"), eq("team")))
        .thenReturn(1, 0, 0);
    when(db.update(contains("not concurrency_guarded"), eq("second"), eq("team"))).thenReturn(1, 0);

    dispatch.deferTeamConcurrency(List.of(first), "project", "team", 5L, 4, now);
    var batch = List.of(first, second);
    dispatch.deferTeamConcurrency(batch, "project", "team", 4L, 4, now);
    dispatch.deferTeamConcurrency(batch, "project", "team", 4L, 4, now);

    verify(db, times(3))
        .update(
            contains("queued_at=coalesce"),
            eq("project"),
            eq("team"),
            eq("TEAM_CONCURRENCY"),
            eq(now),
            eq(now),
            eq("first"),
            eq("TEAM_CONCURRENCY"));
    var subjects = ArgumentCaptor.forClass(String.class);
    verify(guard, times(2))
        .recordGuardViolation(
            eq("team"),
            eq("session"),
            eq("CONCURRENCY"),
            eq("DEFER"),
            subjects.capture(),
            isNull());
    verifyNoMoreInteractions(guard);
    var json = new ObjectMapper();
    var event = json.readTree(subjects.getAllValues().get(0));
    assertThat(event.get("queueItemId").asString()).isEqualTo("first");
    assertThat(event.get("reason").asString()).isEqualTo("TEAM_CONCURRENCY");
    assertThat(event.get("activeConcurrentTurns").asLong()).isEqualTo(5L);
    assertThat(event.get("maxConcurrentTurnsPerTeam").asInt()).isEqualTo(4);
    assertThat(json.readTree(subjects.getValue()).get("queueItemId").asString())
        .isEqualTo("second");
  }

  @Test
  void periodRollsAtLocalMidnight() {
    var t = LocalDateTime.of(2028, 2, 29, 23, 59);
    var day = new Limits("DAY", null, null, null, null, 1);
    var month = new Limits("MONTH", null, null, null, null, 1);
    assertThat(day.start(t)).isEqualTo("2028-02-29T00:00:00");
    assertThat(month.start(t)).isEqualTo("2028-02-01T00:00:00");
    assertThat(month.start(t.plusMinutes(1))).isEqualTo(day.start(t.plusMinutes(1)));
  }

  @Test
  void hardLimitsAndReservationsAreIndependent() {
    var limits = new Limits("TOTAL", 2, 10L, 500L, 200L, 1);
    assertThat(limits.blocked(new Usage(1, 1, new Consumption(8, 499, 199)))).isNull();
    assertThat(limits.blocked(new Usage(1, 2, new Consumption(8, 499, 199))))
        .isEqualTo("WORKSPACE_TURNS");
    assertThat(limits.blocked(new Usage(1, 1, new Consumption(8, 500, 199))))
        .isEqualTo("WORKSPACE_TIME");
    assertThat(limits.blocked(new Usage(1, 1, new Consumption(8, 499, 200))))
        .isEqualTo("WORKSPACE_TOKENS");
    assertThat(limits.blocked(new Usage(2, 2, new Consumption(7, 499, 199))))
        .isEqualTo("WORKSPACE_CONCURRENCY");
  }

  @Test
  void rejectInvalidLimits() {
    for (var limits :
        java.util.List.of(
            new Limits("WEEK", 1, 2L, 3L, 4L, 0),
            new Limits("DAY", 0, 2L, 3L, 4L, 0),
            new Limits("TOTAL", 1, -1L, 3L, 4L, 0),
            new Limits("MONTH", 1, 2L, 0L, 4L, 0),
            new Limits("MONTH", 1, 2L, 3L, 0L, 0))) {
      assertThatThrownBy(limits::validate).isInstanceOf(BizException.class);
    }
  }
}
