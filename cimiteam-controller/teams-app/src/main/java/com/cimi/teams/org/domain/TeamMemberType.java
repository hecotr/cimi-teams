package com.cimi.teams.org.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 团队成员类型枚举（真人 / Agent）。 */
public enum TeamMemberType {

  /** 真人成员（关联 {@code iam_user.id}）。 */
  HUMAN,

  /** Agent 成员（关联 {@code agt_agent_definition.id}）。 */
  AGENT;

  /**
   * 解析成员类型编码（忽略大小写）。
   *
   * @param code 类型编码
   * @return 成员类型枚举
   * @throws BizException 编码为空或非法时抛出 {@code COMMON_4000}
   */
  public static TeamMemberType fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "成员类型不能为空");
    }
    try {
      return TeamMemberType.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的成员类型: " + code);
    }
  }
}
