package com.cimi.teams.query.api;

import java.util.List;
import java.util.Map;

/**
 * 个人工作台首页聚合视图 DTO（PW-001 / PW-008）。
 *
 * @param userId 当前登录用户 ID
 * @param openTodoCount 待处理待办总数
 * @param overdueTodoCount 已逾期待办总数
 * @param todosByKind 按待办类型分组的待处理数量
 * @param unreadNotificationCount 未读站内通知数（最大 99）
 * @param unreadNotificationOverflow 未读通知是否超过 99 上限
 * @param unreadDisplayText 未读角标展示文案（如 {@code "5"} 或 {@code "99+"}）
 * @param projects 我的项目摘要列表
 * @param teams 我的团队摘要列表
 */
public record PersonalWorkbenchDto(
    String userId,
    long openTodoCount,
    long overdueTodoCount,
    Map<String, Long> todosByKind,
    int unreadNotificationCount,
    boolean unreadNotificationOverflow,
    String unreadDisplayText,
    List<MyProjectBriefDto> projects,
    List<MyTeamBriefDto> teams,
    List<CreatedTask> createdTasks) {
  public record CreatedTask(
      String teamId,
      String taskId,
      String title,
      String status,
      java.time.LocalDateTime createTime) {}
}
