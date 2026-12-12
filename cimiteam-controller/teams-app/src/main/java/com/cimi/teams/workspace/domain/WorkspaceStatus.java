package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** Workspace 生命周期状态枚举（{@code phase1-db-schema.md §13.2}）。 */
public enum WorkspaceStatus {

  /** 活跃可读写状态。 */
  ACTIVE,

  /** 已归档只读状态。 */
  ARCHIVED;

  /**
   * 按编码解析 Workspace 状态（忽略大小写）。
   *
   * @param code 状态编码
   * @return 对应的 {@link WorkspaceStatus}
   * @throws BizException 编码非法时抛出 {@code COMMON_4000}
   */
  public static WorkspaceStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "Workspace 状态不能为空");
    }
    try {
      return WorkspaceStatus.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的 Workspace 状态: " + code);
    }
  }
}
