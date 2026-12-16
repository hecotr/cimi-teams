package com.cimi.teams.query.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.TodoSummaryDto;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.UnreadCountDto;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.query.api.PersonalWorkbenchDto;
import com.cimi.teams.query.api.TeamWorkbenchDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link WorkbenchQueryApplicationService} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class WorkbenchQueryApplicationServiceTest {

  @Mock private OrgFacade orgFacade;
  @Mock private TaskFacade taskFacade;
  @Mock private ApprovalFacade approvalFacade;
  @Mock private NotificationFacade notificationFacade;
  @Mock private ProjectFacade projectFacade;

  private WorkbenchQueryApplicationService service;

  @BeforeEach
  void setUp() {
    service =
        new WorkbenchQueryApplicationService(
            orgFacade, taskFacade, approvalFacade, notificationFacade, projectFacade);
  }

  @Test
  void getPersonalWorkbenchAggregatesTodosNotificationsProjectsAndTeams() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0);
    when(approvalFacade.getMyTodoSummary("u-1"))
        .thenReturn(
            new TodoSummaryDto(3L, 1L, Map.of("PERMISSION_APPROVAL", 2L, "CLARIFICATION", 1L)));
    HumanTodoDto todo =
        new HumanTodoDto(
            "todo-1",
            "PERMISSION_APPROVAL",
            "工具审批",
            "{}",
            "team-1",
            "sess-1",
            "task-1",
            "PERMISSION",
            "p-1",
            0,
            "m-agent",
            "act-1",
            "u-1",
            "u-1",
            now,
            false,
            null,
            "OPEN",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            now);
    when(approvalFacade.listMyTodos("u-1", "OPEN", null, null, null, null, 20))
        .thenReturn(new CursorPageResponse<>(List.of(todo), null, false));
    when(notificationFacade.countUnread("u-1")).thenReturn(new UnreadCountDto(7, false, "7"));

    when(orgFacade.isTeamMember("team-1", "u-1")).thenReturn(true);
    when(orgFacade.findTeamById("team-1"))
        .thenReturn(
            Optional.of(
                new TeamSummaryDto(
                    "team-1", "prj-1", "核心研发组", "desc", null, "ACTIVE", "u-1", "v1", "def-1",
                    "conv-1", true, null, 0, 3L, now, now)));
    when(orgFacade.findHumanMember("team-1", "u-1"))
        .thenReturn(
            Optional.of(
                new TeamMemberDto(
                    "m-1", "team-1", "HUMAN", "u-1", null, "张三", "OWNER", false, "负责验收", "ACTIVE",
                    now, null, 0)));

    when(projectFacade.isProjectMember("prj-1", "u-1")).thenReturn(true);
    when(projectFacade.findById("prj-1"))
        .thenReturn(
            Optional.of(
                new ProjectSummaryDto(
                    "prj-1", "PRJ-01", "一期项目", "desc", "u-1", "ACTIVE", "OWNER", 1L, null, null,
                    now, now, 0)));

    PersonalWorkbenchDto result = service.getPersonalWorkbench("u-1", List.of(), List.of());

    assertThat(result.openTodoCount()).isEqualTo(3L);
    assertThat(result.overdueTodoCount()).isEqualTo(1L);
    assertThat(result.unreadNotificationCount()).isEqualTo(7);
    assertThat(result.teams()).hasSize(1);
    assertThat(result.teams().get(0).myRole()).isEqualTo("OWNER");
    assertThat(result.projects()).hasSize(1);
    assertThat(result.projects().get(0).code()).isEqualTo("PRJ-01");
  }

  @Test
  void getTeamWorkbenchAggregatesMembersAndTaskBoard() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0);
    when(orgFacade.findTeamById("team-1"))
        .thenReturn(
            Optional.of(
                new TeamSummaryDto(
                    "team-1", "prj-1", "核心研发组", "desc", null, "ACTIVE", "u-1", "v1", "def-1",
                    "conv-1", true, null, 0, 2L, now, now)));
    when(orgFacade.isTeamMember("team-1", "u-1")).thenReturn(true);
    when(projectFacade.findById("prj-1"))
        .thenReturn(
            Optional.of(
                new ProjectSummaryDto(
                    "prj-1", "PRJ-01", "一期项目", "desc", "u-1", "ACTIVE", "OWNER", 1L, null, null,
                    now, now, 0)));

    TeamMemberDto human =
        new TeamMemberDto(
            "m-1", "team-1", "HUMAN", "u-1", null, "张三", "OWNER", false, "验收", "ACTIVE", now, null,
            0);
    TeamMemberDto agent =
        new TeamMemberDto(
            "m-2", "team-1", "AGENT", null, "agt-1", "开发A", "MEMBER", true, "研发", "ACTIVE", now,
            null, 0);
    when(orgFacade.listActiveMembers("team-1")).thenReturn(List.of(human, agent));

    TaskDto t1 = sampleTask("t-1", "team-1", "实现接口", "IN_PROGRESS", false, "m-2", now);
    TaskDto t2 = sampleTask("t-2", "team-1", "修复阻塞", "BLOCKED", true, "m-2", now);
    TaskDto t3 = sampleTask("t-3", "team-1", "初始化库表", "DONE", false, "m-1", now);
    when(taskFacade.listTasksByTeam("team-1")).thenReturn(List.of(t1, t2, t3));
    when(approvalFacade.listMyTodos("u-1", "OPEN", null, "team-1", null, null, 20))
        .thenReturn(new CursorPageResponse<>(List.of(), null, false));

    TeamWorkbenchDto result = service.getTeamWorkbench("u-1", "team-1", false);

    assertThat(result.teamName()).isEqualTo("核心研发组");
    assertThat(result.projectName()).isEqualTo("一期项目");
    assertThat(result.totalTasks()).isEqualTo(3);
    assertThat(result.inProgressTasks()).isEqualTo(1);
    assertThat(result.blockedTasks()).isEqualTo(1);
    assertThat(result.pausedTasks()).isEqualTo(1);
    assertThat(result.completedTasks()).isEqualTo(1);
    assertThat(result.memberStatuses()).hasSize(2);
    assertThat(result.memberStatuses().get(1).activeTaskCount()).isEqualTo(2);
    assertThat(result.taskBoard().get("IN_PROGRESS")).hasSize(1);
    assertThat(result.taskBoard().get("DONE")).hasSize(1);
  }

  @Test
  void getTeamWorkbenchRejectsNonMember() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0);
    when(orgFacade.findTeamById("team-1"))
        .thenReturn(
            Optional.of(
                new TeamSummaryDto(
                    "team-1", "prj-1", "核心研发组", "desc", null, "ACTIVE", "u-1", "v1", "def-1",
                    "conv-1", true, null, 0, 2L, now, now)));
    when(orgFacade.isTeamMember("team-1", "u-outsider")).thenReturn(false);

    assertThatThrownBy(() -> service.getTeamWorkbench("u-outsider", "team-1", false))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4030);
  }

  private static TaskDto sampleTask(
      String id,
      String teamId,
      String title,
      String status,
      boolean paused,
      String assignee,
      LocalDateTime now) {
    return new TaskDto(
        id,
        teamId,
        "sess-1",
        id,
        null,
        0,
        title,
        "desc",
        null,
        status,
        paused,
        paused ? now : null,
        paused ? "手动暂停" : null,
        "BLOCKED".equals(status) ? "等待上游" : null,
        null,
        "HIGH",
        "m-1",
        "m-1",
        assignee,
        "m-1",
        "MANUAL",
        null,
        now,
        "DONE".equals(status) ? now : null,
        0,
        "conv-task",
        "ws-1",
        null,
        List.of(),
        false,
        null,
        0,
        now,
        now);
  }
}
