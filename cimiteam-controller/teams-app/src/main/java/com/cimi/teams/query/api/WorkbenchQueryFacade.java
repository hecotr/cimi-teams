package com.cimi.teams.query.api;

import java.util.List;

/**
 * 跨模块只读工作台聚合门面契约（{@code query.api}，PW-001 ~ PW-008 / TW-001 ~ TW-004）。
 *
 * <p>严格通过 {@code OrgFacade}、{@code TaskFacade}、{@code ApprovalFacade}、{@code
 * NotificationFacade}、{@code ProjectFacade} 只读聚合视图，严禁跨模块直接访问底层表。
 */
public interface WorkbenchQueryFacade {

  /**
   * 聚合当前登录用户的个人工作台首页数据（待办数、未读通知数、我的项目与团队摘要，PW-001）。
   *
   * @param userId 当前登录用户 ID
   * @param projectIds 可选关注的项目 ID 列表
   * @param teamIds 可选关注的团队 ID 列表
   * @return 个人工作台聚合 DTO
   */
  PersonalWorkbenchDto getPersonalWorkbench(
      String userId, List<String> projectIds, List<String> teamIds);

  /**
   * 聚合指定团队主页与任务看板数据（团队概览、成员状态面板、按状态分组的任务看板，TW-001 ~ TW-004）。
   *
   * @param userId 当前登录用户 ID
   * @param teamId 团队 ID
   * @param bypassMembershipCheck 是否跳过成员归属校验（仅平台超级管理员使用）
   * @return 团队工作台聚合 DTO
   */
  TeamWorkbenchDto getTeamWorkbench(String userId, String teamId, boolean bypassMembershipCheck);
}
