package com.cimi.teams.query.application;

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
import com.cimi.teams.query.api.MyProjectBriefDto;
import com.cimi.teams.query.api.MyTeamBriefDto;
import com.cimi.teams.query.api.PersonalWorkbenchDto;
import com.cimi.teams.query.api.TaskBoardItemDto;
import com.cimi.teams.query.api.TeamMemberStatusDto;
import com.cimi.teams.query.api.TeamWorkbenchDto;
import com.cimi.teams.query.api.WorkbenchQueryFacade;
import com.cimi.teams.query.domain.WorkbenchAggregationPolicy;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 跨模块只读工作台聚合应用服务（实现 {@link WorkbenchQueryFacade}，PW-001 ~ PW-008 / TW-001 ~ TW-004）。
 *
 * <p>严格通过 {@link OrgFacade}、{@link TaskFacade}、{@link ApprovalFacade}、{@link NotificationFacade}、
 * {@link ProjectFacade} 聚合只读视图，严禁跨模块直接访问底层表或 Mapper。
 */
@Service
public class WorkbenchQueryApplicationService implements WorkbenchQueryFacade {

  private static final String TODO_STATUS_OPEN = "OPEN";
  private static final int TODO_DISCOVERY_LIMIT = 20;

  private final OrgFacade orgFacade;
  private final TaskFacade taskFacade;
  private final ApprovalFacade approvalFacade;
  private final NotificationFacade notificationFacade;
  private final ProjectFacade projectFacade;

  /**
   * 构造工作台只读聚合应用服务。
   *
   * @param orgFacade 团队组织门面
   * @param taskFacade 任务门面
   * @param approvalFacade 待办与审批门面
   * @param notificationFacade 站内通知门面
   * @param projectFacade 项目门面
   */
  public WorkbenchQueryApplicationService(
      OrgFacade orgFacade,
      TaskFacade taskFacade,
      ApprovalFacade approvalFacade,
      NotificationFacade notificationFacade,
      ProjectFacade projectFacade) {
    this.orgFacade = Objects.requireNonNull(orgFacade);
    this.taskFacade = Objects.requireNonNull(taskFacade);
    this.approvalFacade = Objects.requireNonNull(approvalFacade);
    this.notificationFacade = Objects.requireNonNull(notificationFacade);
    this.projectFacade = Objects.requireNonNull(projectFacade);
  }

  @Override
  public PersonalWorkbenchDto getPersonalWorkbench(
      String userId, List<String> projectIds, List<String> teamIds) {
    String validUserId = WorkbenchAggregationPolicy.requireId(userId, "用户 ID");

    TodoSummaryDto todoSummary = approvalFacade.getMyTodoSummary(validUserId);
    long openTodoCount = todoSummary != null ? todoSummary.open() : 0L;
    long overdueTodoCount = todoSummary != null ? todoSummary.overdue() : 0L;
    Map<String, Long> todosByKind =
        todoSummary != null && todoSummary.byKind() != null ? todoSummary.byKind() : Map.of();

    UnreadCountDto unreadCount = notificationFacade.countUnread(validUserId);
    int unread = unreadCount != null ? unreadCount.unreadCount() : 0;
    boolean overflow = unreadCount != null && unreadCount.unreadOverflow();
    String displayText = unreadCount != null ? unreadCount.displayText() : "0";

    List<String> todoDerivedTeamIds = extractTeamIdsFromOpenTodos(validUserId);
    List<String> candidateTeamIds =
        WorkbenchAggregationPolicy.mergeDistinctIds(
            teamIds == null || teamIds.isEmpty() ? orgFacade.activeTeamIds(validUserId) : teamIds,
            todoDerivedTeamIds);
    var created = new ArrayList<PersonalWorkbenchDto.CreatedTask>();

    List<MyTeamBriefDto> myTeams = new ArrayList<>();
    List<String> teamDerivedProjectIds = new ArrayList<>();
    for (String teamId : candidateTeamIds) {
      if (!orgFacade.isTeamMember(teamId, validUserId)) {
        continue;
      }
      Optional<TeamSummaryDto> teamOpt = orgFacade.findTeamById(teamId);
      if (teamOpt.isEmpty()) {
        continue;
      }
      TeamSummaryDto team = teamOpt.get();
      var human = orgFacade.findHumanMember(teamId, validUserId);
      String myRole = human.map(TeamMemberDto::teamRole).orElse(null);
      human
          .filter(m -> "ACTIVE".equals(m.status()))
          .ifPresent(
              m -> {
                for (var task : taskFacade.listTasksByTeam(teamId)) {
                  if (teamId.equals(task.teamId()) && m.id().equals(task.creatorMemberId()))
                    created.add(
                        new PersonalWorkbenchDto.CreatedTask(
                            teamId, task.id(), task.title(), task.status(), task.createTime()));
                }
              });
      myTeams.add(
          new MyTeamBriefDto(
              team.id(),
              team.projectId(),
              team.name(),
              team.status(),
              team.defaultConversationId(),
              team.memberCount(),
              myRole));
      if (team.projectId() != null && !team.projectId().isBlank()) {
        teamDerivedProjectIds.add(team.projectId());
      }
    }

    List<String> candidateProjectIds =
        WorkbenchAggregationPolicy.mergeDistinctIds(projectIds, teamDerivedProjectIds);
    List<MyProjectBriefDto> myProjects = new ArrayList<>();
    for (String projectId : candidateProjectIds) {
      if (!projectFacade.isProjectMember(projectId, validUserId)) {
        continue;
      }
      Optional<ProjectSummaryDto> projectOpt = projectFacade.findById(projectId);
      if (projectOpt.isEmpty()) {
        continue;
      }
      ProjectSummaryDto project = projectOpt.get();
      myProjects.add(
          new MyProjectBriefDto(
              project.id(), project.code(), project.name(), project.status(), project.teamCount()));
    }

    return new PersonalWorkbenchDto(
        validUserId,
        openTodoCount,
        overdueTodoCount,
        todosByKind,
        unread,
        overflow,
        displayText,
        List.copyOf(myProjects),
        List.copyOf(myTeams),
        created.stream()
            .sorted(
                java.util.Comparator.comparing(
                        PersonalWorkbenchDto.CreatedTask::createTime,
                        java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                    .thenComparing(PersonalWorkbenchDto.CreatedTask::taskId))
            .toList());
  }

  @Override
  public TeamWorkbenchDto getTeamWorkbench(
      String userId, String teamId, boolean bypassMembershipCheck) {
    String validUserId = WorkbenchAggregationPolicy.requireId(userId, "用户 ID");
    String validTeamId = WorkbenchAggregationPolicy.requireId(teamId, "团队 ID");

    TeamSummaryDto team =
        orgFacade
            .findTeamById(validTeamId)
            .orElseThrow(
                () -> new BizException(CommonErrorCode.COMMON_4040, "团队不存在: " + validTeamId));

    if (!bypassMembershipCheck && !orgFacade.isTeamMember(validTeamId, validUserId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "无权查看该团队工作台");
    }

    String projectName =
        team.projectId() != null
            ? projectFacade.findById(team.projectId()).map(ProjectSummaryDto::name).orElse(null)
            : null;

    List<TeamMemberDto> members = orgFacade.listActiveMembers(validTeamId);
    List<TaskDto> tasks = taskFacade.listTasksByTeam(validTeamId);
    List<TaskDto> safeTasks = tasks != null ? tasks : List.of();
    List<TeamMemberDto> safeMembers = members != null ? members : List.of();

    long teamOpenTodos = countTeamOpenTodos(validUserId, validTeamId);

    Map<String, List<String>> activeTasksByMember = new LinkedHashMap<>();
    List<TaskBoardItemDto> boardItems = new ArrayList<>(safeTasks.size());
    int inProgressCount = 0;
    int blockedCount = 0;
    int pausedCount = 0;
    int completedCount = 0;

    for (TaskDto task : safeTasks) {
      String normalizedStatus = WorkbenchAggregationPolicy.normalizeStatus(task.status());
      if (WorkbenchAggregationPolicy.STATUS_IN_PROGRESS.equals(normalizedStatus)) {
        inProgressCount++;
      }
      if (WorkbenchAggregationPolicy.STATUS_BLOCKED.equals(normalizedStatus)) {
        blockedCount++;
      }
      if (task.paused()) {
        pausedCount++;
      }
      if (WorkbenchAggregationPolicy.isCompletedTaskStatus(normalizedStatus)) {
        completedCount++;
      }
      if (task.assigneeMemberId() != null
          && !task.assigneeMemberId().isBlank()
          && WorkbenchAggregationPolicy.isActiveTaskStatus(normalizedStatus)) {
        activeTasksByMember
            .computeIfAbsent(task.assigneeMemberId(), k -> new ArrayList<>())
            .add(task.id());
      }
      boardItems.add(
          new TaskBoardItemDto(
              task.id(),
              task.title(),
              normalizedStatus,
              task.priority(),
              task.assigneeMemberId(),
              task.paused(),
              task.blockedReason(),
              task.dueAt(),
              task.updateTime()));
    }

    List<TeamMemberStatusDto> memberStatuses =
        safeMembers.stream()
            .map(
                member -> {
                  List<String> assigned = activeTasksByMember.getOrDefault(member.id(), List.of());
                  return new TeamMemberStatusDto(
                      member.id(),
                      member.displayName(),
                      member.memberType(),
                      member.teamRole(),
                      member.leader(),
                      member.status(),
                      assigned.size(),
                      List.copyOf(assigned));
                })
            .toList();

    Map<String, List<TaskBoardItemDto>> taskBoard =
        WorkbenchAggregationPolicy.groupTasksByStatus(boardItems);
    Map<String, Long> taskCountsByStatus = WorkbenchAggregationPolicy.countTasksByStatus(taskBoard);

    return new TeamWorkbenchDto(
        team.id(),
        team.name(),
        team.status(),
        team.projectId(),
        projectName,
        team.defaultConversationId(),
        teamOpenTodos,
        safeTasks.size(),
        inProgressCount,
        blockedCount,
        pausedCount,
        completedCount,
        memberStatuses,
        taskCountsByStatus,
        taskBoard);
  }

  private List<String> extractTeamIdsFromOpenTodos(String userId) {
    CursorPageResponse<HumanTodoDto> page =
        approvalFacade.listMyTodos(
            userId, TODO_STATUS_OPEN, null, null, null, null, TODO_DISCOVERY_LIMIT);
    if (page == null || page.items() == null || page.items().isEmpty()) {
      return List.of();
    }
    return page.items().stream()
        .map(HumanTodoDto::teamId)
        .filter(id -> id != null && !id.isBlank())
        .toList();
  }

  private long countTeamOpenTodos(String userId, String teamId) {
    CursorPageResponse<HumanTodoDto> page =
        approvalFacade.listMyTodos(
            userId, TODO_STATUS_OPEN, null, teamId, null, null, TODO_DISCOVERY_LIMIT);
    if (page == null || page.items() == null) {
      return 0L;
    }
    return page.items().size();
  }
}
