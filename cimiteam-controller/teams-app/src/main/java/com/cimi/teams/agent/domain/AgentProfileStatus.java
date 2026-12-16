package com.cimi.teams.agent.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * Agent 定义 / 白名单状态枚举（{@code phase1-db-schema.md §5.2}）。
 *
 * <p>停用（{@link #DISABLED}）后不可被新加入团队，已在团队中的成员也不再被唤醒。
 */
public enum AgentProfileStatus {

  /** 启用状态：在白名单中可见并可加入团队执行。 */
  ACTIVE,

  /** 停用状态：禁止新加入团队，已有成员不再唤醒。 */
  DISABLED;

  /**
   * 解析 Agent 状态字符串（忽略前后空白与大小写）。
   *
   * @param raw 原始状态字符串
   * @return 对应的 {@link AgentProfileStatus} 枚举值
   * @throws BizException 当状态为空或非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static AgentProfileStatus parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "Agent 状态不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (AgentProfileStatus value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "非法的 Agent 状态: " + raw);
  }
}
