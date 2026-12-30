package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 文件锁状态枚举（{@code phase1-db-schema.md §13.4}）。 */
public enum FileLockStatus {

  /** 持有中。 */
  HELD,

  /** 持有者正常释放。 */
  RELEASED,

  /** 租约已过期。 */
  EXPIRED,

  /** 团队管理员强制释放。 */
  FORCE_RELEASED;

  /**
   * 按编码解析文件锁状态（忽略大小写）。
   *
   * @param code 状态编码
   * @return 对应的 {@link FileLockStatus}
   * @throws BizException 编码非法时抛出 {@code COMMON_4000}
   */
  public static FileLockStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "文件锁状态不能为空");
    }
    try {
      return FileLockStatus.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的文件锁状态: " + code);
    }
  }
}
