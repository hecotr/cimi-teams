package com.cimi.teams.org.infrastructure;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.org.domain.TeamMemberRole;
import com.cimi.teams.org.domain.TeamMemberStatus;
import com.cimi.teams.org.domain.TeamMemberType;
import com.cimi.teams.platform.security.permission.TeamAccessStrategy;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 团队级访问控制策略实现。
 *
 * <p>自动被 {@code platform-security} 的 {@code DefaultTeamsPermissionEvaluator} 发现并注入，基于 {@code
 * org_team_member} 执行团队级权限隔离（遵循 fail-closed 原则，未知权限标识一律拒绝）。
 */
@Component
public class TeamAccessStrategyImpl implements TeamAccessStrategy {

  /** 团队只读访问权限标识。 */
  public static final String PERM_READ = "team:read";

  /** 团队发言权限标识（OWNER / ADMIN / MEMBER）。 */
  public static final String PERM_SPEAK = "team:speak";

  /** 团队管理访问权限标识（OWNER / ADMIN）。 */
  public static final String PERM_MANAGE = "team:manage";

  /** 团队所有者专属权限标识（仅 OWNER）。 */
  public static final String PERM_OWNER = "team:owner";

  private static final Set<String> READ_PERMISSIONS = Set.of(PERM_READ, "read", "member");
  private static final Set<String> SPEAK_PERMISSIONS = Set.of(PERM_SPEAK, "speak", "im:speak");
  private static final Set<String> MANAGE_PERMISSIONS =
      Set.of(
          PERM_MANAGE,
          "team:write",
          "team:admin",
          "manage",
          "write",
          "admin",
          "team:member:manage",
          "team:version:publish");
  private static final Set<String> OWNER_PERMISSIONS =
      Set.of(PERM_OWNER, "owner", "team:archive", "team:delete");

  private final TeamMemberMapper memberMapper;

  /**
   * 构造团队访问控制策略。
   *
   * @param memberMapper 团队成员 Mapper
   */
  public TeamAccessStrategyImpl(TeamMemberMapper memberMapper) {
    this.memberMapper = memberMapper;
  }

  @Override
  public boolean hasAccess(TeamsPrincipal principal, String teamId, String permission) {
    if (principal == null || teamId == null || teamId.isBlank()) {
      return false;
    }
    TeamMemberEntity member =
        memberMapper.selectOne(
            new LambdaQueryWrapper<TeamMemberEntity>()
                .eq(TeamMemberEntity::getTeamId, teamId)
                .eq(TeamMemberEntity::getUserId, principal.userId())
                .eq(TeamMemberEntity::getMemberType, TeamMemberType.HUMAN.name())
                .eq(TeamMemberEntity::getStatus, TeamMemberStatus.ACTIVE.name()));
    if (member == null || member.getTeamRole() == null) {
      return false;
    }

    TeamMemberRole role = TeamMemberRole.fromCode(member.getTeamRole());
    if (permission == null || permission.isBlank()) {
      return true;
    }

    String normalized = permission.trim().toLowerCase(Locale.ROOT);
    if (READ_PERMISSIONS.contains(normalized)) {
      return true;
    }
    if (SPEAK_PERMISSIONS.contains(normalized)) {
      return role.canSpeak();
    }
    if (MANAGE_PERMISSIONS.contains(normalized)) {
      return role.canManageTeam();
    }
    if (OWNER_PERMISSIONS.contains(normalized)) {
      return role.isOwner();
    }
    return false;
  }
}
