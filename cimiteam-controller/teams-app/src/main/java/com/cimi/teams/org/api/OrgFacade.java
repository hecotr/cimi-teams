package com.cimi.teams.org.api;

import java.util.List;
import java.util.Optional;

/**
 * 组织与团队模块对外门面契约（{@code org.api}）。
 *
 * <p>供 {@code im}、{@code session}、{@code task}、{@code router}、{@code query} 等其他业务模块在不越过 Spring
 * Modulith 边界的前提下查询团队与成员信息。
 */
public interface OrgFacade {
  /** 在签发授权的事务内锁定团队，防止并发转让或归档。 */
  boolean lockActiveOwnership(String teamId, String userId);

  /**
   * 按 ID 查询团队摘要。
   *
   * @param teamId 团队 ID
   * @return 团队摘要，不存在时返回 {@link Optional#empty()}
   */
  Optional<TeamSummaryDto> findTeamById(String teamId);

  /**
   * 要求指定团队存在且处于活跃（{@code ACTIVE}）状态。
   *
   * @param teamId 团队 ID
   * @return 活跃团队摘要
   * @throws com.cimi.teams.platform.core.error.BizException 团队不存在抛出 {@code COMMON_4040}，非活跃状态抛出
   *     {@code TEAM_4222}
   */
  TeamSummaryDto requireActiveTeam(String teamId);

  /** 对真人发言检查当前团队和项目状态、项目写权限。 */
  void requireContributor(String teamId, String userId);

  /**
   * 列出指定团队下全部活跃（{@code ACTIVE}）成员。
   *
   * @param teamId 团队 ID
   * @return 活跃成员列表
   */
  List<TeamMemberDto> listActiveMembers(String teamId);

  List<String> activeTeamIds(String userId);

  /**
   * 查询指定团队当前的活跃 Leader 成员。
   *
   * @param teamId 团队 ID
   * @return Leader 成员，未设置时返回 {@link Optional#empty()}
   */
  Optional<TeamMemberDto> findLeaderMember(String teamId);

  /**
   * 判断指定真人用户是否为团队有效成员（{@code ACTIVE}）。
   *
   * @param teamId 团队 ID
   * @param userId 平台用户 ID
   * @return 是活跃成员返回 {@code true}
   */
  boolean isTeamMember(String teamId, String userId);

  /**
   * 按团队 ID 与成员 ID 查询成员详情。
   *
   * @param teamId 团队 ID
   * @param memberId 成员 ID
   * @return 成员详情，不存在时返回 {@link Optional#empty()}
   */
  Optional<TeamMemberDto> findMemberById(String teamId, String memberId);

  /**
   * 按团队 ID 与用户 ID 查询真人成员详情（非 {@code REMOVED}）。
   *
   * @param teamId 团队 ID
   * @param userId 平台用户 ID
   * @return 真人成员详情，不存在时返回 {@link Optional#empty()}
   */
  Optional<TeamMemberDto> findHumanMember(String teamId, String userId);

  List<String> projectTeamIds(String projectId);

  List<TeamSummaryDto> allTeams();

  boolean matchesConfirmedVersion(String teamId, String versionId);

  void bindWorkflow(String teamId, String definitionId, String actor, int expectedVersion);
}
