package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Workspace 路径安全规范化与文件锁领域规则（纯 Java，零框架依赖）。
 *
 * <p>集中校验以下核心不变量：
 *
 * <ul>
 *   <li>路径防穿越（禁止 {@code ..}、{@code .}、空字节、控制字符与编码穿越 {@code %2e%2e}）；
 *   <li>文件与目录路径规范化（统一以 {@code /} 开头、折叠重复斜杠、去尾斜杠）；
 *   <li>文件大小上限与文本预览上限（1 MB）；
 *   <li>文件锁租约时长（10~1800 秒，默认 300 秒）、过期判定、冲突拒绝（{@code WSP_4231}）与释放权限校验。
 * </ul>
 */
public final class WorkspacePathRules {

  /** 路径最大长度（对齐 {@code ws_file.rel_path varchar(1024)}）。 */
  public static final int MAX_PATH_LENGTH = 1024;

  /** 文件名最大长度（对齐 {@code ws_file.name varchar(256)}）。 */
  public static final int MAX_FILE_NAME_LENGTH = 256;

  /** 默认文件锁租约时长（秒）。 */
  public static final int DEFAULT_LOCK_TTL_SECONDS = 300;

  /** 最小文件锁租约时长（秒）。 */
  public static final int MIN_LOCK_TTL_SECONDS = 10;

  /** 最大文件锁租约时长（秒，对齐 {@code phase1-api.md §19.2}）。 */
  public static final int MAX_LOCK_TTL_SECONDS = 1800;

  /** 文本文件在线预览大小上限（1 MB，对齐 {@code phase1-api.md §10.2}）。 */
  public static final long MAX_PREVIEW_SIZE_BYTES = 1024L * 1024L;

  /** 默认单文件上传大小上限（100 MB）。 */
  public static final long MAX_UPLOAD_SIZE_BYTES = 100L * 1024L * 1024L;

  /** 默认预签名 URL 有效期（秒，对齐 {@code phase1-api.md §10.1}）。 */
  public static final int DEFAULT_PRESIGNED_TTL_SECONDS = 600;

  private static final String ROOT_PATH = "/";
  private static final String ENCODED_TRAVERSAL_MARKER = "%2e%2e";

  private WorkspacePathRules() {}

  /**
   * 规范化并校验 Workspace 内的文件路径（不允许为根路径 {@code /}）。
   *
   * @param rawPath 原始相对路径
   * @return 规范化后的相对路径（始终以 {@code /} 开头，不含尾斜杠）
   * @throws BizException 路径为空、超长、为根目录或包含路径穿越片段时抛出 {@code COMMON_4000}
   */
  public static String normalizeFilePath(String rawPath) {
    if (rawPath == null || rawPath.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件路径不能为空");
    }
    String normalized = normalizePathInternal(rawPath);
    if (ROOT_PATH.equals(normalized)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件路径不能为根目录 '/'");
    }
    return normalized;
  }

  /**
   * 规范化并校验 Workspace 内的目录路径（允许为空或 {@code /}，默认返回 {@code /}）。
   *
   * @param rawPath 原始目录路径
   * @return 规范化后的目录路径（根目录为 {@code /}，子目录不带尾斜杠）
   * @throws BizException 路径超长或包含路径穿越片段时抛出 {@code COMMON_4000}
   */
  public static String normalizeDirectoryPath(String rawPath) {
    if (rawPath == null || rawPath.isBlank()) {
      return ROOT_PATH;
    }
    return normalizePathInternal(rawPath);
  }

  /**
   * 校验文件名合法性（非空、不超过 256 字符、不含路径分隔符或穿越片段）。
   *
   * @param name 文件名
   * @return 去除首尾空白后的文件名
   * @throws BizException 文件名非法时抛出 {@code COMMON_4000}
   */
  public static String validateFileName(String name) {
    if (name == null || name.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件名不能为空");
    }
    String trimmed = name.trim();
    if (trimmed.length() > MAX_FILE_NAME_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件名长度不能超过 " + MAX_FILE_NAME_LENGTH);
    }
    if (trimmed.contains("/")
        || trimmed.contains("\\")
        || trimmed.contains("\0")
        || ".".equals(trimmed)
        || "..".equals(trimmed)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件名包含非法字符: " + name);
    }
    return trimmed;
  }

  /**
   * 校验文件大小是否在允许范围内。
   *
   * @param sizeBytes 文件字节数
   * @param maxSizeBytes 允许的最大字节数
   * @throws BizException 小于 0 抛出 {@code COMMON_4000}，超过上限抛出 {@code FILE_4221}
   */
  public static void validateFileSize(long sizeBytes, long maxSizeBytes) {
    if (sizeBytes < 0) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件大小不能为负数");
    }
    if (sizeBytes > maxSizeBytes) {
      throw new BizException(TeamsErrorCode.FILE_4221, "文件大小超过限制（最大允许 " + maxSizeBytes + " 字节）");
    }
  }

  /**
   * 校验文件锁租约时长（秒）。
   *
   * @param ttlSeconds 请求的租约时长，为 {@code null} 时取默认值 300 秒
   * @return 校验后的有效租约时长（秒）
   * @throws BizException 超出 [10, 1800] 范围时抛出 {@code COMMON_4000}
   */
  public static int validateLockTtl(Integer ttlSeconds) {
    int ttl = ttlSeconds == null ? DEFAULT_LOCK_TTL_SECONDS : ttlSeconds;
    if (ttl < MIN_LOCK_TTL_SECONDS || ttl > MAX_LOCK_TTL_SECONDS) {
      throw new BizException(
          CommonErrorCode.COMMON_4000,
          "文件锁租约时长必须在 " + MIN_LOCK_TTL_SECONDS + " 至 " + MAX_LOCK_TTL_SECONDS + " 秒之间");
    }
    return ttl;
  }

  /**
   * 判断文件锁是否已过期（{@code expiresAt <= now} 视为已过期）。
   *
   * @param expiresAt 租约到期时间
   * @param now 当前时间
   * @return 已过期返回 {@code true}
   */
  public static boolean isLockExpired(LocalDateTime expiresAt, LocalDateTime now) {
    return expiresAt == null || !expiresAt.isAfter(now);
  }

  /**
   * 判断文件锁当前是否处于有效持有状态。
   *
   * @param status 锁状态
   * @param expiresAt 租约到期时间
   * @param now 当前时间
   * @return 有效持有返回 {@code true}
   */
  public static boolean isLockActive(
      FileLockStatus status, LocalDateTime expiresAt, LocalDateTime now) {
    return status == FileLockStatus.HELD && !isLockExpired(expiresAt, now);
  }

  /**
   * 校验请求者是否可以获取或续期指定文件锁。
   *
   * <p>规则：若已有未过期的 {@code HELD} 锁且持有者不是请求者，则拒绝并抛出 {@code WSP_4231}； 若锁已过期或持有者与请求者相同，则允许接管或续期。
   *
   * @param existingStatus 已有锁状态
   * @param existingHolderMemberId 已有锁持有者成员 ID
   * @param existingExpiresAt 已有锁到期时间
   * @param requesterMemberId 请求者成员 ID
   * @param now 当前时间
   * @param lockDetails 冲突时附带的锁详情（写入 {@code details.lock}）
   * @throws BizException 文件已被他人锁定时抛出 {@code WSP_4231}
   */
  public static void assertLockCanBeAcquired(
      FileLockStatus existingStatus,
      String existingHolderMemberId,
      LocalDateTime existingExpiresAt,
      String requesterMemberId,
      LocalDateTime now,
      Map<String, Object> lockDetails) {
    if (isLockActive(existingStatus, existingExpiresAt, now)
        && !existingHolderMemberId.equals(requesterMemberId)) {
      throw new BizException(
          TeamsErrorCode.WSP_4231,
          "文件已被其他成员锁定",
          Map.of("lock", lockDetails == null ? Map.of() : lockDetails));
    }
  }

  /**
   * 校验写操作（上传覆盖、移动、删除）未被其他成员锁定。
   *
   * @param existingStatus 已有锁状态
   * @param holderMemberId 锁持有者成员 ID
   * @param expiresAt 锁到期时间
   * @param actorMemberId 当前操作者成员 ID
   * @param now 当前时间
   * @param lockDetails 冲突时附带的锁详情
   * @throws BizException 文件被他人锁定时抛出 {@code WSP_4231}
   */
  public static void assertNotLockedByOther(
      FileLockStatus existingStatus,
      String holderMemberId,
      LocalDateTime expiresAt,
      String actorMemberId,
      LocalDateTime now,
      Map<String, Object> lockDetails) {
    if (isLockActive(existingStatus, expiresAt, now) && !holderMemberId.equals(actorMemberId)) {
      throw new BizException(
          TeamsErrorCode.WSP_4231,
          "文件正被其他成员锁定，禁止变更",
          Map.of("lock", lockDetails == null ? Map.of() : lockDetails));
    }
  }

  /**
   * 校验是否允许释放文件锁（仅持有者或团队管理员可释放处于 {@code HELD} 状态的锁）。
   *
   * @param existingStatus 当前锁状态
   * @param holderMemberId 持有者成员 ID
   * @param requesterMemberId 请求释放者成员 ID
   * @param isTeamAdmin 请求者是否为团队管理员或超级管理员
   * @throws BizException 锁非 HELD 状态抛出 {@code COMMON_4221}；无权释放抛出 {@code COMMON_4030}
   */
  public static void assertLockCanBeReleased(
      FileLockStatus existingStatus,
      String holderMemberId,
      String requesterMemberId,
      boolean isTeamAdmin) {
    if (existingStatus != FileLockStatus.HELD) {
      throw new BizException(CommonErrorCode.COMMON_4221, "文件锁已释放或已过期，无需重复释放");
    }
    if (!isTeamAdmin && !holderMemberId.equals(requesterMemberId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅锁持有者或团队管理员可以释放该文件锁");
    }
  }

  /**
   * 校验 Workspace 当前处于活跃状态（已归档 Workspace 只读）。
   *
   * @param status Workspace 状态
   * @throws BizException 已归档时抛出 {@code COMMON_4221}
   */
  public static void assertWorkspaceActive(WorkspaceStatus status) {
    if (status != WorkspaceStatus.ACTIVE) {
      throw new BizException(CommonErrorCode.COMMON_4221, "Workspace 已归档，处于只读状态");
    }
  }

  /**
   * 构造团队 Workspace 默认根路径。
   *
   * @param teamId 团队 ID
   * @return 规范化根路径
   */
  public static String buildTeamRootPath(String teamId) {
    return "/teams/" + teamId;
  }

  /**
   * 构造任务 Workspace 默认根路径。
   *
   * @param teamId 团队 ID
   * @param rootTaskId 根任务 ID
   * @return 规范化根路径
   */
  public static String buildTaskRootPath(String teamId, String rootTaskId) {
    return "/teams/" + teamId + "/tasks/" + rootTaskId;
  }

  /**
   * 从规范化路径中提取末段文件名或目录名。
   *
   * @param normalizedPath 规范化路径（如 {@code /docs/design.md}）
   * @return 末段名称（如 {@code design.md}）
   */
  public static String extractFileName(String normalizedPath) {
    int lastSlash = normalizedPath.lastIndexOf('/');
    return lastSlash >= 0 ? normalizedPath.substring(lastSlash + 1) : normalizedPath;
  }

  /**
   * 判断候选路径是否位于目标目录下（支持指定递归深度）。
   *
   * @param dirPath 规范化后的目录路径（如 {@code /} 或 {@code /docs}）
   * @param candidatePath 规范化后的候选文件/目录路径
   * @param maxDepth 最大层级深度（{@code >= 1}，1 表示仅直接子项）
   * @return 匹配返回 {@code true}
   */
  public static boolean isWithinDirectoryDepth(String dirPath, String candidatePath, int maxDepth) {
    if (candidatePath == null || candidatePath.equals(dirPath)) {
      return false;
    }
    String relative;
    if (ROOT_PATH.equals(dirPath)) {
      if (!candidatePath.startsWith(ROOT_PATH)) {
        return false;
      }
      relative = candidatePath.substring(1);
    } else {
      String prefix = dirPath + "/";
      if (!candidatePath.startsWith(prefix)) {
        return false;
      }
      relative = candidatePath.substring(prefix.length());
    }
    if (relative.isEmpty()) {
      return false;
    }
    int depth = 1;
    for (int i = 0; i < relative.length(); i++) {
      if (relative.charAt(i) == '/') {
        depth++;
      }
    }
    return depth <= Math.max(1, maxDepth);
  }

  private static String normalizePathInternal(String rawPath) {
    String trimmed = rawPath.trim();
    if (trimmed.length() > MAX_PATH_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "路径长度不能超过 " + MAX_PATH_LENGTH);
    }
    for (int i = 0; i < trimmed.length(); i++) {
      char ch = trimmed.charAt(i);
      if (ch == '\0' || ch < 0x20 || ch == 0x7F) {
        throw new BizException(CommonErrorCode.COMMON_4000, "路径包含非法控制字符");
      }
    }
    if (trimmed.toLowerCase(Locale.ROOT).contains(ENCODED_TRAVERSAL_MARKER)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法路径，禁止路径穿越");
    }

    String unified = trimmed.replace('\\', '/');
    String[] rawSegments = unified.split("/");
    List<String> validSegments = new ArrayList<>();
    for (String segment : rawSegments) {
      if (segment.isEmpty()) {
        continue;
      }
      if (".".equals(segment) || "..".equals(segment)) {
        throw new BizException(CommonErrorCode.COMMON_4000, "非法路径，禁止路径穿越: " + rawPath);
      }
      validSegments.add(segment);
    }
    if (validSegments.isEmpty()) {
      return ROOT_PATH;
    }
    return "/" + String.join("/", validSegments);
  }
}
