package com.cimi.teams.org.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 团队成员状态枚举。 */
public enum TeamMemberStatus {

  /** 正常活跃成员。 */
  ACTIVE,

  /** 已暂停成员（用于 Agent 成员临时暂停响应与执行）。 */
  PAUSED,

  /** 已移出团队的历史成员。 */
  REMOVED;

  /**
   * 解析成员状态编码（忽略大小写）。
   *
   * @param code 状态编码
   * @return 成员状态枚举
   * @throws BizException 编码为空或非法时抛出 {@code COMMON_4000}
   */
  public static TeamMemberStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "成员状态不能为空");
    }
    try {
      return TeamMemberStatus.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的成员状态: " + code);
    }
  }

  /**
   * 判断成员当前是否仍在团队中（{@link #ACTIVE} 或 {@link #PAUSED}）。
   *
   * @return 在团队中返回 {@code true}
   */
  public boolean isPresent() {
    return this == ACTIVE || this == PAUSED;
  }
}
