package com.cimi.teams.agent.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * Agent 执行提供方类型枚举（{@code phase1-db-schema.md §5.1}，AG-062）。
 *
 * <p>首期唯一启用 {@link #OPENCODE_ACP}，三期支持 {@link #CIMI_HARNESS}。
 */
public enum AgentProviderType {

  /** OpenCode ACP 执行提供方（一期唯一启用）。 */
  OPENCODE_ACP,

  /** Cimi Harness 执行提供方（部署兼容 Worker 后启用）。 */
  CIMI_HARNESS;

  /**
   * 解析执行提供方编码（忽略前后空白与大小写）。
   *
   * @param raw 原始提供方编码
   * @return 对应的 {@link AgentProviderType} 枚举值
   * @throws BizException 当编码为空或不受支持时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static AgentProviderType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "执行提供方编码不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    for (AgentProviderType value : values()) {
      if (value.name().equals(normalized)) {
        return value;
      }
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "不支持的执行提供方类型: " + raw);
  }
}
