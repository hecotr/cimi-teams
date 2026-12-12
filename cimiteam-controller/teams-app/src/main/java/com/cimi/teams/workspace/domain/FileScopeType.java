package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 文件权限归属范围类型枚举（{@code phase1-db-schema.md §13.1}）。 */
public enum FileScopeType {

  /** 会话消息附件。 */
  MESSAGE,

  /** 团队工作空间文件。 */
  TEAM,

  /** 任务工作空间文件。 */
  TASK;

  /**
   * 按编码解析文件范围类型（忽略大小写）。
   *
   * @param code 范围类型编码
   * @return 对应的 {@link FileScopeType}
   * @throws BizException 编码非法时抛出 {@code COMMON_4000}
   */
  public static FileScopeType fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件归属范围类型不能为空");
    }
    try {
      return FileScopeType.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的文件归属范围类型: " + code);
    }
  }
}
