package com.cimi.teams.project.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 项目领域规则校验工具类。
 *
 * <p>纯 Java 领域逻辑（零框架依赖），集中封装项目编码/名称格式校验、归档只读门禁、 归档前置检查、至少保留一名 OWNER 约束及乐观锁版本比对。
 */
public final class ProjectDomainRules {

  /** 项目编码最小长度。 */
  public static final int PROJECT_CODE_MIN_LENGTH = 2;

  /** 项目编码最大长度（对齐 {@code prj_project.code varchar(32)}）。 */
  public static final int PROJECT_CODE_MAX_LENGTH = 32;

  /** 项目名称最大长度（对齐 {@code prj_project.name varchar(128)}）。 */
  public static final int PROJECT_NAME_MAX_LENGTH = 128;

  /** 项目描述最大长度。 */
  public static final int PROJECT_DESCRIPTION_MAX_LENGTH = 2000;

  /** 项目编码正则：大写字母开头，后跟 1~31 位大写字母、数字、下划线或连字符。 */
  private static final Pattern PROJECT_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_-]{1,31}$");

  private ProjectDomainRules() {
    throw new UnsupportedOperationException("Utility class cannot be instantiated");
  }

  /**
   * 规范化并校验项目编码（去除首尾空白并转为大写）。
   *
   * @param rawCode 原始项目编码
   * @return 规范化后的大写项目编码
   * @throws BizException 当编码为空、长度越界或格式不合法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String normalizeAndValidateCode(String rawCode) {
    if (rawCode == null || rawCode.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "项目编码不能为空");
    }
    String normalized = rawCode.trim().toUpperCase(Locale.ROOT);
    if (normalized.length() < PROJECT_CODE_MIN_LENGTH
        || normalized.length() > PROJECT_CODE_MAX_LENGTH
        || !PROJECT_CODE_PATTERN.matcher(normalized).matches()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "项目编码需以字母开头，长度 2~32 位，仅允许字母、数字、下划线与连字符");
    }
    return normalized;
  }

  /**
   * 校验并规范化项目名称。
   *
   * @param rawName 原始项目名称
   * @return 去除首尾空白后的项目名称
   * @throws BizException 当名称为空或超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateName(String rawName) {
    if (rawName == null || rawName.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "项目名称不能为空");
    }
    String trimmed = rawName.trim();
    if (trimmed.length() > PROJECT_NAME_MAX_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "项目名称长度不能超过 " + PROJECT_NAME_MAX_LENGTH + " 个字符");
    }
    return trimmed;
  }

  /**
   * 校验项目描述长度。
   *
   * @param description 项目描述（允许为 {@code null}）
   * @throws BizException 当描述超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static void validateDescription(String description) {
    if (description != null && description.length() > PROJECT_DESCRIPTION_MAX_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "项目描述长度不能超过 " + PROJECT_DESCRIPTION_MAX_LENGTH + " 个字符");
    }
  }

  /**
   * 要求项目处于 {@link ProjectStatus#ACTIVE} 状态，归档项目禁止修改或变更成员。
   *
   * @param status 当前项目状态
   * @param projectId 项目 ID
   * @throws BizException 当项目已归档时抛出 {@link CommonErrorCode#COMMON_4221}
   */
  public static void requireActive(ProjectStatus status, String projectId) {
    if (status != ProjectStatus.ACTIVE) {
      throw new BizException(CommonErrorCode.COMMON_4221, "项目已归档，禁止修改或变更成员: " + projectId);
    }
  }

  /**
   * 要求项目处于 {@link ProjectStatus#ARCHIVED} 状态（用于取消归档）。
   *
   * @param status 当前项目状态
   * @param projectId 项目 ID
   * @throws BizException 当项目未归档时抛出 {@link CommonErrorCode#COMMON_4221}
   */
  public static void requireArchived(ProjectStatus status, String projectId) {
    if (status != ProjectStatus.ARCHIVED) {
      throw new BizException(CommonErrorCode.COMMON_4221, "项目当前未归档，无法取消归档: " + projectId);
    }
  }

  /**
   * 校验项目是否满足归档前置条件：当前必须活跃且项目下不存在启用中的团队。
   *
   * @param status 当前项目状态
   * @param enabledTeamCount 项目下处于启用状态的团队数量
   * @throws BizException 已归档时抛出 {@link CommonErrorCode#COMMON_4221}，存在启用中团队时抛出 {@link
   *     TeamsErrorCode#PRJ_4221}
   */
  public static void requireCanArchive(ProjectStatus status, long enabledTeamCount) {
    if (status == ProjectStatus.ARCHIVED) {
      throw new BizException(CommonErrorCode.COMMON_4221, "项目已处于归档状态");
    }
    if (enabledTeamCount > 0) {
      throw new BizException(TeamsErrorCode.PRJ_4221);
    }
  }

  /**
   * 移除成员时校验项目至少保留一名 {@link ProjectMemberRole#OWNER}。
   *
   * @param targetRole 被移除成员的当前角色
   * @param currentOwnerCount 项目当前 OWNER 总数
   * @throws BizException 当尝试移除最后一名 OWNER 时抛出 {@link CommonErrorCode#COMMON_4221}
   */
  public static void requireRemainingOwnerOnRemoval(
      ProjectMemberRole targetRole, long currentOwnerCount) {
    if (targetRole == ProjectMemberRole.OWNER && currentOwnerCount <= 1) {
      throw new BizException(CommonErrorCode.COMMON_4221, "项目至少需要保留一名 OWNER，无法移除最后一名 OWNER");
    }
  }

  /**
   * 变更成员角色时校验项目至少保留一名 {@link ProjectMemberRole#OWNER}。
   *
   * @param currentRole 成员当前角色
   * @param newRole 成员目标角色
   * @param currentOwnerCount 项目当前 OWNER 总数
   * @throws BizException 当尝试降级最后一名 OWNER 时抛出 {@link CommonErrorCode#COMMON_4221}
   */
  public static void requireRemainingOwnerOnRoleChange(
      ProjectMemberRole currentRole, ProjectMemberRole newRole, long currentOwnerCount) {
    if (currentRole == ProjectMemberRole.OWNER
        && newRole != ProjectMemberRole.OWNER
        && currentOwnerCount <= 1) {
      throw new BizException(CommonErrorCode.COMMON_4221, "项目至少需要保留一名 OWNER，无法降级最后一名 OWNER");
    }
  }

  /**
   * 校验乐观锁版本号是否一致。
   *
   * @param currentVersion 数据库当前版本号
   * @param expectedVersion 请求携带的预期版本号（为 {@code null} 时跳过预检）
   * @throws BizException 版本不一致时抛出 {@link CommonErrorCode#COMMON_4090} 并携带 {@code currentVersion}
   */
  public static void requireVersionMatch(Integer currentVersion, Integer expectedVersion) {
    if (expectedVersion != null && !expectedVersion.equals(currentVersion)) {
      throw new BizException(
          CommonErrorCode.COMMON_4090,
          "项目版本冲突，请刷新后重试",
          Map.of("currentVersion", currentVersion == null ? 0 : currentVersion));
    }
  }
}
