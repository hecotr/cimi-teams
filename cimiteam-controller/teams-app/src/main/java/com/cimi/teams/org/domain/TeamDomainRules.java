package com.cimi.teams.org.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 团队与成员领域业务规则集合（纯 Java，零框架依赖）。
 *
 * <p>集中封装名称/职责校验、归档只读门禁、停用/启用/归档/删除状态机、Leader 唯一性、最后一名 OWNER 保护、Agent
 * 暂停/恢复规则、乐观锁版本校验及团队配置完整性校验（TM-030）。
 */
public final class TeamDomainRules {

  /** 团队名称最大长度。 */
  public static final int MAX_TEAM_NAME_LENGTH = 64;

  /** 团队描述最大长度。 */
  public static final int MAX_DESCRIPTION_LENGTH = 2000;

  /** 团队图标最大长度。 */
  public static final int MAX_ICON_LENGTH = 256;

  /** 成员显示名最大长度。 */
  public static final int MAX_DISPLAY_NAME_LENGTH = 64;

  /** 成员职责说明最大长度。 */
  public static final int MAX_RESPONSIBILITY_LENGTH = 2000;

  /** 版本备注最大长度。 */
  public static final int MAX_REMARK_LENGTH = 256;

  /** 校验编码：缺少活跃真人成员。 */
  public static final String ISSUE_NO_HUMAN_MEMBER = "NO_HUMAN_MEMBER";

  /** 校验编码：缺少团队 OWNER。 */
  public static final String ISSUE_NO_OWNER = "NO_OWNER";

  /** 校验编码：存在多个 Leader。 */
  public static final String ISSUE_MULTIPLE_LEADERS = "MULTIPLE_LEADERS";

  /** 校验编码：存在 Agent 成员但未设置 Leader。 */
  public static final String ISSUE_NO_LEADER = "NO_LEADER";

  /** 校验编码：当前 Leader 非活跃状态。 */
  public static final String ISSUE_LEADER_NOT_ACTIVE = "LEADER_NOT_ACTIVE";

  /** 校验编码：缺少协作定义绑定。 */
  public static final String ISSUE_NO_COLLAB_DEFINITION = "NO_COLLAB_DEFINITION";

  /** 校验编码（警告）：Agent 成员未填写职责说明。 */
  public static final String ISSUE_AGENT_NO_RESPONSIBILITY = "AGENT_NO_RESPONSIBILITY";

  private TeamDomainRules() {}

  /**
   * 校验并规范化团队名称。
   *
   * @param rawName 原始名称
   * @return 去除首尾空白后的合法名称
   */
  public static String validateTeamName(String rawName) {
    if (rawName == null || rawName.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "团队名称不能为空");
    }
    String trimmed = rawName.trim();
    if (trimmed.length() > MAX_TEAM_NAME_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "团队名称长度不能超过 " + MAX_TEAM_NAME_LENGTH + " 个字符");
    }
    return trimmed;
  }

  /**
   * 校验团队描述长度。
   *
   * @param description 团队描述
   */
  public static void validateDescription(String description) {
    if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "团队描述长度不能超过 " + MAX_DESCRIPTION_LENGTH + " 个字符");
    }
  }

  /**
   * 校验团队图标长度。
   *
   * @param icon 图标 URL 或编码
   */
  public static void validateIcon(String icon) {
    if (icon != null && icon.length() > MAX_ICON_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "团队图标长度不能超过 " + MAX_ICON_LENGTH + " 个字符");
    }
  }

  /**
   * 校验并规范化成员团队内显示名。
   *
   * @param rawDisplayName 原始显示名
   * @return 去除首尾空白后的合法显示名
   */
  public static String validateDisplayName(String rawDisplayName) {
    if (rawDisplayName == null || rawDisplayName.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "成员显示名不能为空");
    }
    String trimmed = rawDisplayName.trim();
    if (trimmed.length() > MAX_DISPLAY_NAME_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "成员显示名长度不能超过 " + MAX_DISPLAY_NAME_LENGTH + " 个字符");
    }
    return trimmed;
  }

  /**
   * 校验成员职责说明长度。
   *
   * @param responsibility 职责说明
   */
  public static void validateResponsibility(String responsibility) {
    if (responsibility != null && responsibility.length() > MAX_RESPONSIBILITY_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "成员职责说明长度不能超过 " + MAX_RESPONSIBILITY_LENGTH + " 个字符");
    }
  }

  /**
   * 校验版本备注长度。
   *
   * @param remark 版本备注
   */
  public static void validateRemark(String remark) {
    if (remark != null && remark.length() > MAX_REMARK_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "版本说明长度不能超过 " + MAX_REMARK_LENGTH + " 个字符");
    }
  }

  /**
   * 根据成员类型解析并校验团队角色。
   *
   * <p>Agent 成员固定为 {@link TeamMemberRole#MEMBER}；真人成员缺省为 {@link TeamMemberRole#MEMBER}。
   *
   * @param memberType 成员类型
   * @param rawRoleCode 请求中的角色编码（可为空）
   * @return 合法的团队角色
   */
  public static TeamMemberRole resolveMemberRole(TeamMemberType memberType, String rawRoleCode) {
    if (memberType == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "成员类型不能为空");
    }
    if (memberType == TeamMemberType.AGENT) {
      if (rawRoleCode == null || rawRoleCode.isBlank()) {
        return TeamMemberRole.MEMBER;
      }
      TeamMemberRole parsed = TeamMemberRole.fromCode(rawRoleCode);
      if (parsed != TeamMemberRole.MEMBER) {
        throw new BizException(
            CommonErrorCode.COMMON_4221, "Agent 成员角色固定为 MEMBER，不允许设置为 " + parsed);
      }
      return TeamMemberRole.MEMBER;
    }
    if (rawRoleCode == null || rawRoleCode.isBlank()) {
      return TeamMemberRole.MEMBER;
    }
    return TeamMemberRole.fromCode(rawRoleCode);
  }

  /**
   * 断言团队未归档（归档团队只读，禁止一切写操作）。
   *
   * @param status 当前团队状态
   */
  public static void assertNotArchived(TeamStatus status) {
    if (status == TeamStatus.ARCHIVED) {
      throw new BizException(CommonErrorCode.COMMON_4221, "已归档团队处于只读状态，禁止修改");
    }
  }

  /**
   * 断言团队允许停用（仅 {@link TeamStatus#ACTIVE} 可停用）。
   *
   * @param status 当前团队状态
   */
  public static void assertCanDisable(TeamStatus status) {
    assertNotArchived(status);
    if (status != TeamStatus.ACTIVE) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅活跃中的团队可以停用，当前状态: " + status);
    }
  }

  /**
   * 断言团队允许重新启用（仅 {@link TeamStatus#DISABLED} 可启用）。
   *
   * @param status 当前团队状态
   */
  public static void assertCanEnable(TeamStatus status) {
    assertNotArchived(status);
    if (status != TeamStatus.DISABLED) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅已停用的团队可以重新启用，当前状态: " + status);
    }
  }

  /**
   * 断言团队允许归档（TM-009）。
   *
   * @param status 当前团队状态
   * @param hasRunningTasks 是否存在进行中的任务
   */
  public static void assertCanArchive(TeamStatus status, boolean hasRunningTasks) {
    if (status == TeamStatus.ARCHIVED) {
      throw new BizException(CommonErrorCode.COMMON_4221, "团队已处于归档状态");
    }
    if (hasRunningTasks) {
      throw new BizException(TeamsErrorCode.TEAM_4224, "团队仍有进行中的任务，不能归档");
    }
  }

  /**
   * 断言团队允许删除（TM-011：运行过的团队不能删除，只能归档）。
   *
   * @param status 当前团队状态
   * @param hasRun 是否曾运行过任务
   */
  public static void assertCanDelete(TeamStatus status, boolean hasRun) {
    assertNotArchived(status);
    if (hasRun) {
      throw new BizException(TeamsErrorCode.TEAM_4223, "团队已运行过任务，不能删除，请改为归档");
    }
  }

  /**
   * 断言允许移除目标成员（至少保留 1 名 OWNER）。
   *
   * @param targetRole 被移除成员的角色
   * @param totalOwnerCount 当前活跃 OWNER 总数
   */
  public static void assertCanRemoveMember(TeamMemberRole targetRole, long totalOwnerCount) {
    if (targetRole == TeamMemberRole.OWNER && totalOwnerCount <= 1) {
      throw new BizException(CommonErrorCode.COMMON_4221, "不能移除团队最后一名 OWNER");
    }
  }

  /**
   * 断言允许变更成员角色（Agent 不可改角色，且不能降级最后一名 OWNER）。
   *
   * @param memberType 成员类型
   * @param currentRole 当前角色
   * @param targetRole 目标角色
   * @param totalOwnerCount 当前活跃 OWNER 总数
   */
  public static void assertCanChangeMemberRole(
      TeamMemberType memberType,
      TeamMemberRole currentRole,
      TeamMemberRole targetRole,
      long totalOwnerCount) {
    if (memberType == TeamMemberType.AGENT && targetRole != TeamMemberRole.MEMBER) {
      throw new BizException(CommonErrorCode.COMMON_4221, "Agent 成员角色固定为 MEMBER，禁止修改");
    }
    if (currentRole == TeamMemberRole.OWNER
        && targetRole != TeamMemberRole.OWNER
        && totalOwnerCount <= 1) {
      throw new BizException(CommonErrorCode.COMMON_4221, "不能降级团队最后一名 OWNER");
    }
  }

  /**
   * 断言成员可被设为 Leader（仅 {@link TeamMemberStatus#ACTIVE} 成员可担任 Leader）。
   *
   * @param status 成员当前状态
   */
  public static void assertCanSetLeader(TeamMemberStatus status) {
    if (status != TeamMemberStatus.ACTIVE) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅活跃成员可以被设为团队 Leader");
    }
  }

  /**
   * 断言团队内 Leader 唯一性不变式（在团队中的成员最多只能有 1 名 Leader）。
   *
   * @param presentMembers 在团队中的成员列表
   */
  public static void assertSingleLeaderInvariant(List<MemberSnapshot> presentMembers) {
    if (presentMembers == null) {
      return;
    }
    long leaderCount =
        presentMembers.stream()
            .filter(m -> m.status() != null && m.status().isPresent() && m.leader())
            .count();
    if (leaderCount > 1) {
      throw new BizException(CommonErrorCode.COMMON_4091, "团队中最多只能存在一名 Leader");
    }
  }

  /**
   * 断言允许暂停成员（仅活跃的 Agent 成员可暂停）。
   *
   * @param memberType 成员类型
   * @param status 当前成员状态
   */
  public static void assertCanPauseMember(TeamMemberType memberType, TeamMemberStatus status) {
    if (memberType != TeamMemberType.AGENT) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅支持暂停 Agent 成员");
    }
    if (status != TeamMemberStatus.ACTIVE) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅活跃中的 Agent 成员允许暂停，当前状态: " + status);
    }
  }

  /**
   * 断言允许恢复成员（仅已暂停的 Agent 成员可恢复）。
   *
   * @param memberType 成员类型
   * @param status 当前成员状态
   */
  public static void assertCanResumeMember(TeamMemberType memberType, TeamMemberStatus status) {
    if (memberType != TeamMemberType.AGENT) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅支持恢复 Agent 成员");
    }
    if (status != TeamMemberStatus.PAUSED) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅已暂停的 Agent 成员允许恢复，当前状态: " + status);
    }
  }

  /**
   * 校验乐观锁期望版本号。
   *
   * @param expectedVersion 请求携带的期望版本（为空时跳过）
   * @param currentVersion 数据库当前版本
   */
  public static void assertVersionMatches(Integer expectedVersion, Integer currentVersion) {
    if (expectedVersion == null) {
      return;
    }
    int actual = currentVersion == null ? 0 : currentVersion;
    if (!expectedVersion.equals(actual)) {
      throw new BizException(
          CommonErrorCode.COMMON_4090, "数据已被其他操作修改，请刷新后重试", Map.of("currentVersion", actual));
    }
  }

  /**
   * 执行团队配置完整性校验（TM-030）。
   *
   * <p>核心校验规则：
   *
   * <ul>
   *   <li>必须绑定协作定义（{@code NO_COLLAB_DEFINITION}）；
   *   <li>必须至少包含 1 名活跃真人成员（{@code NO_HUMAN_MEMBER}）；
   *   <li>必须至少包含 1 名活跃 OWNER（{@code NO_OWNER}）；
   *   <li>团队内最多只能有 1 名 Leader（{@code MULTIPLE_LEADERS}）；
   *   <li>存在 Agent 成员时必须设置 1 名活跃 Leader（{@code NO_LEADER}）；
   *   <li>已设置的 Leader 必须处于 {@link TeamMemberStatus#ACTIVE} 状态（{@code LEADER_NOT_ACTIVE}）；
   *   <li>Agent 成员未填写职责说明时给出警告（{@code AGENT_NO_RESPONSIBILITY}）。
   * </ul>
   *
   * @param collabDefinitionId 绑定的协作定义 ID
   * @param members 当前成员快照列表
   * @return 校验结果
   */
  public static TeamValidationResult validateTeamConfiguration(
      String collabDefinitionId, List<MemberSnapshot> members) {
    List<TeamValidationIssue> issues = new ArrayList<>();
    if (collabDefinitionId == null || collabDefinitionId.isBlank()) {
      issues.add(TeamValidationIssue.error(ISSUE_NO_COLLAB_DEFINITION, null, "团队未绑定协作定义"));
    }

    List<MemberSnapshot> presentMembers =
        members == null
            ? List.of()
            : members.stream().filter(m -> m.status() != null && m.status().isPresent()).toList();

    long activeHumanCount =
        presentMembers.stream()
            .filter(
                m ->
                    m.memberType() == TeamMemberType.HUMAN && m.status() == TeamMemberStatus.ACTIVE)
            .count();
    if (activeHumanCount < 1) {
      issues.add(TeamValidationIssue.error(ISSUE_NO_HUMAN_MEMBER, null, "团队至少需要 1 名活跃真人成员"));
    }

    long activeOwnerCount =
        presentMembers.stream()
            .filter(
                m ->
                    m.memberType() == TeamMemberType.HUMAN
                        && m.status() == TeamMemberStatus.ACTIVE
                        && m.teamRole() == TeamMemberRole.OWNER)
            .count();
    if (activeOwnerCount < 1) {
      issues.add(TeamValidationIssue.error(ISSUE_NO_OWNER, null, "团队至少需要 1 名活跃 OWNER"));
    }

    List<MemberSnapshot> leaders = presentMembers.stream().filter(MemberSnapshot::leader).toList();
    if (leaders.size() > 1) {
      issues.add(TeamValidationIssue.error(ISSUE_MULTIPLE_LEADERS, null, "团队中不能设置超过 1 名 Leader"));
    }
    for (MemberSnapshot leader : leaders) {
      if (leader.status() != TeamMemberStatus.ACTIVE) {
        issues.add(
            TeamValidationIssue.error(
                ISSUE_LEADER_NOT_ACTIVE, leader.memberId(), "团队 Leader 必须处于活跃状态"));
      }
    }

    boolean hasAgent =
        presentMembers.stream().anyMatch(m -> m.memberType() == TeamMemberType.AGENT);
    boolean hasActiveLeader = leaders.stream().anyMatch(m -> m.status() == TeamMemberStatus.ACTIVE);
    if (hasAgent && !hasActiveLeader) {
      issues.add(TeamValidationIssue.error(ISSUE_NO_LEADER, null, "团队中有 Agent 成员时必须设置有效 Leader"));
    }

    for (MemberSnapshot member : presentMembers) {
      if (member.memberType() == TeamMemberType.AGENT
          && (member.responsibility() == null || member.responsibility().isBlank())) {
        issues.add(
            TeamValidationIssue.warn(
                ISSUE_AGENT_NO_RESPONSIBILITY, member.memberId(), "Agent 成员未填写职责说明"));
      }
    }

    boolean valid =
        issues.stream().noneMatch(i -> TeamValidationIssue.LEVEL_ERROR.equals(i.level()));
    return new TeamValidationResult(valid, issues);
  }
}
