package com.cimi.teams.query.api;

import java.util.List;
import java.util.Map;

/**
 * 团队主页/看板聚合视图 DTO（TW-001 ~ TW-004）。
 *
 * @param teamId 团队 ID
 * @param teamName 团队名称
 * @param teamStatus 团队状态
 * @param projectId 所属项目 ID
 * @param projectName 所属项目名称
 * @param defaultConversationId 默认群组会话 ID
 * @param openTodoCount 当前用户在该团队的待处理待办数
 * @param totalTasks 团队任务总数
 * @param inProgressTasks 进行中任务数
 * @param blockedTasks 阻塞中任务数
 * @param pausedTasks 暂停中任务数
 * @param completedTasks 已完成任务数
 * @param memberStatuses 成员状态面板列表
 * @param taskCountsByStatus 按状态分组的任务数量汇总
 * @param taskBoard 按状态分组的任务看板列
 */
public record TeamWorkbenchDto(
    String teamId,
    String teamName,
    String teamStatus,
    String projectId,
    String projectName,
    String defaultConversationId,
    long openTodoCount,
    int totalTasks,
    int inProgressTasks,
    int blockedTasks,
    int pausedTasks,
    int completedTasks,
    List<TeamMemberStatusDto> memberStatuses,
    Map<String, Long> taskCountsByStatus,
    Map<String, List<TaskBoardItemDto>> taskBoard) {}
