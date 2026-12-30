package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * Workspace 类型枚举（{@code phase1-db-schema.md §13.2}）。
 *
 * <ul>
 *   <li>{@link #TEAM}：团队共享工作空间，存放团队长期资料；
 *   <li>{@link #TASK}：任务工作空间，绑定根任务，存放任务执行过程中的协作文件。
 * </ul>
 */
public enum WorkspaceType {

  /** 团队工作空间。 */
  TEAM,

  /** 任务工作空间。 */
  TASK;

  /**
   * 按编码解析 Workspace 类型（忽略大小写）。
   *
   * @param code 类型编码
   * @return 对应的 {@link WorkspaceType}
   * @throws BizException 编码为空或不合法时抛出 {@code COMMON_4000}
   */
  public static WorkspaceType fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "Workspace 类型不能为空");
    }
    try {
      return WorkspaceType.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的 Workspace 类型: " + code);
    }
  }
}
