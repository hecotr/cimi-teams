package com.cimi.teams.project.infrastructure;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.platform.security.permission.ProjectAccessStrategy;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.project.domain.ProjectMemberRole;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 项目级访问控制策略实现。
 *
 * <p>自动被 {@code platform-security} 的 {@code DefaultTeamsPermissionEvaluator} 发现并注入， 实现基于 {@code
 * prj_project_member} 的项目级权限隔离（遵循 fail-closed 原则，未知权限标识一律拒绝）。
 */
@Component
public class ProjectAccessStrategyImpl implements ProjectAccessStrategy {

  /** 项目只读访问权限标识。 */
  public static final String PERM_READ = "project:read";

  /** 项目管理访问权限标识（OWNER / ADMIN）。 */
  public static final String PERM_MANAGE = "project:manage";

  /** 项目所有者专属权限标识（仅 OWNER）。 */
  public static final String PERM_OWNER = "project:owner";

  private static final Set<String> READ_PERMISSIONS = Set.of(PERM_READ, "read", "member");
  private static final Set<String> MANAGE_PERMISSIONS =
      Set.of(
          PERM_MANAGE, "project:write", "project:admin", "manage", "write", "admin", "team:create");
  private static final Set<String> OWNER_PERMISSIONS =
      Set.of(PERM_OWNER, "owner", "project:archive", "project:member:role");

  private final ProjectMemberMapper memberMapper;

  /**
   * 构造项目访问控制策略。
   *
   * @param memberMapper 项目成员 Mapper
   */
  public ProjectAccessStrategyImpl(ProjectMemberMapper memberMapper) {
    this.memberMapper = memberMapper;
  }

  @Override
  public boolean hasAccess(TeamsPrincipal principal, String projectId, String permission) {
    if (principal == null || projectId == null || projectId.isBlank()) {
      return false;
    }
    ProjectMemberEntity member =
        memberMapper.selectOne(
            new LambdaQueryWrapper<ProjectMemberEntity>()
                .eq(ProjectMemberEntity::getProjectId, projectId)
                .eq(ProjectMemberEntity::getUserId, principal.userId()));
    if (member == null || member.getRole() == null) {
      return false;
    }

    ProjectMemberRole role = ProjectMemberRole.fromCode(member.getRole());
    if (permission == null || permission.isBlank()) {
      return true;
    }

    String normalized = permission.trim().toLowerCase(Locale.ROOT);
    if (READ_PERMISSIONS.contains(normalized)) {
      return true;
    }
    if (MANAGE_PERMISSIONS.contains(normalized)) {
      return role.canManageProject();
    }
    if (OWNER_PERMISSIONS.contains(normalized)) {
      return role.isOwner();
    }
    return false;
  }
}
