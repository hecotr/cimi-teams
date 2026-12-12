package com.cimi.teams.definition.domain;

import java.util.Locale;

/**
 * 团队协作模式枚举（CD-003）。
 *
 * <p>一期内置默认采用 {@link #LEADER_CENTRALIZED}（Leader 中心化 + 显式 @），其余模式为二期协作定义编辑预留。
 */
public enum CollabMode {

  /** Leader 中心化协作：真人未显式 @ 时默认由 Leader 响应并协调分发。 */
  LEADER_CENTRALIZED,

  /** 直接协作：成员间直接显式 @ 交互。 */
  DIRECT,

  /** 阶段化协作：按预设阶段门禁依次推进。 */
  STAGED,

  /** 圆桌协作：固定参与者按轮次发言收敛。 */
  ROUNDTABLE;

  /** 历史表结构草案中的中心化模式别名，解析时兼容映射到 {@link #LEADER_CENTRALIZED}。 */
  private static final String LEGACY_CENTRALIZED_ALIAS = "CENTRALIZED";

  /**
   * 按编码解析协作模式，兼容历史别名 {@code CENTRALIZED}。
   *
   * @param code 协作模式编码
   * @return 对应的 {@link CollabMode}
   * @throws IllegalArgumentException 当编码为空白或无法识别时抛出
   */
  public static CollabMode fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("协作模式编码不能为空");
    }
    String normalized = code.trim().toUpperCase(Locale.ROOT);
    if (LEGACY_CENTRALIZED_ALIAS.equals(normalized)) {
      return LEADER_CENTRALIZED;
    }
    try {
      return CollabMode.valueOf(normalized);
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("不支持的协作模式: " + code, ex);
    }
  }
}
