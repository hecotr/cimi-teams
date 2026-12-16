package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.util.Map;
import java.util.Objects;

/** 任务领域基础业务规则校验器（纯 Java）。 */
public final class TaskDomainRules {

  /** 任务标题最大长度。 */
  public static final int MAX_TITLE_LENGTH = 256;

  private static final String DETAIL_CURRENT_VERSION = "currentVersion";

  private TaskDomainRules() {}

  /**
   * 校验并规范化任务标题。
   *
   * @param title 原始标题
   * @return 去除首尾空白后的合法标题
   */
  public static String requireValidTitle(String title) {
    if (title == null || title.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "任务标题不能为空");
    }
    String trimmed = title.trim();
    if (trimmed.length() > MAX_TITLE_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "任务标题长度不能超过 " + MAX_TITLE_LENGTH + " 字符");
    }
    return trimmed;
  }

  /**
   * 校验乐观锁版本号；当 {@code expectedVersion} 非空且与当前版本不一致时抛出 {@link CommonErrorCode#COMMON_4090}。
   *
   * @param expectedVersion 请求期望版本（可为空）
   * @param currentVersion 数据库当前版本
   */
  public static void verifyVersion(Integer expectedVersion, Integer currentVersion) {
    if (expectedVersion == null) {
      return;
    }
    int actual = currentVersion == null ? 0 : currentVersion;
    if (!Objects.equals(expectedVersion, actual)) {
      throw new BizException(
          CommonErrorCode.COMMON_4090, "任务版本已变更，请刷新后重试", Map.of(DETAIL_CURRENT_VERSION, actual));
    }
  }

  /**
   * 校验任务是否满足删除条件（TK-005：仅限未开始、无下游依赖的子任务）。
   *
   * @param parentId 父任务 ID（根任务为 {@code null}）
   * @param status 当前状态
   * @param hasDownstreamDependencies 是否存在下游依赖
   */
  public static void requireDeletable(
      String parentId, TaskStatus status, boolean hasDownstreamDependencies) {
    if (parentId == null || parentId.isBlank()) {
      throw new BizException(TeamsErrorCode.TASK_4223, "根任务不允许删除，请使用取消操作");
    }
    if (status != TaskStatus.BACKLOG && status != TaskStatus.READY) {
      throw new BizException(TeamsErrorCode.TASK_4223, "仅未开始的子任务允许删除");
    }
    if (hasDownstreamDependencies) {
      throw new BizException(TeamsErrorCode.TASK_4223, "任务存在下游依赖，不能删除");
    }
  }

  /**
   * 校验任务是否允许归档（TK-011：仅终态根任务允许归档）。
   *
   * @param parentId 父任务 ID
   * @param status 当前状态
   */
  public static void requireArchivable(String parentId, TaskStatus status) {
    if (parentId != null && !parentId.isBlank()) {
      throw new BizException(TeamsErrorCode.TASK_4220, "仅根任务支持归档");
    }
    if (status != TaskStatus.COMPLETED && status != TaskStatus.CANCELLED) {
      throw new BizException(TeamsErrorCode.TASK_4220, "仅已完成或已取消的终态根任务允许归档");
    }
  }
}
