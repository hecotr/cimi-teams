package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/** 产物可见范围枚举（{@code phase1-db-schema.md §13.5}）。 */
public enum ArtifactVisibility {

  /** 仅任务相关成员可见。 */
  TASK_MEMBERS,

  /** 团队全体成员可见。 */
  TEAM;

  /**
   * 按编码解析产物可见范围（忽略大小写；为空时默认返回 {@link #TEAM}）。
   *
   * @param code 可见范围编码
   * @return 对应的 {@link ArtifactVisibility}
   * @throws BizException 编码非法时抛出 {@code COMMON_4000}
   */
  public static ArtifactVisibility fromCodeOrDefault(String code) {
    if (code == null || code.isBlank()) {
      return TEAM;
    }
    try {
      return ArtifactVisibility.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的产物可见范围: " + code);
    }
  }
}
