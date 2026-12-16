package com.cimi.teams.org.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 团队生命周期状态枚举。
 *
 * <p>纯 Java 领域枚举，不依赖任何基础设施框架。
 */
public enum TeamStatus {

  /** 启用活跃中，允许创建任务、变更成员与发布配置版本。 */
  ACTIVE,

  /** 已停用，停止接收新任务委托，但允许查看与重新启用。 */
  DISABLED,

  /** 已归档，进入只读状态，禁止修改信息、变更成员或重新启用。 */
  ARCHIVED;

  /**
   * 解析团队状态编码（忽略大小写，兼容 {@code ENABLED} 作为 {@link #ACTIVE} 别名）。
   *
   * @param code 状态编码
   * @return 对应枚举值
   * @throws BizException 编码为空或非法时抛出 {@code COMMON_4000}
   */
  public static TeamStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "团队状态不能为空");
    }
    String normalized = code.trim().toUpperCase(Locale.ROOT);
    if ("ENABLED".equals(normalized)) {
      return ACTIVE;
    }
    try {
      return TeamStatus.valueOf(normalized);
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的团队状态: " + code);
    }
  }

  /**
   * 判断是否为活跃状态。
   *
   * @return 活跃返回 {@code true}
   */
  public boolean isActive() {
    return this == ACTIVE;
  }

  /**
   * 判断是否为停用状态。
   *
   * @return 停用返回 {@code true}
   */
  public boolean isDisabled() {
    return this == DISABLED;
  }

  /**
   * 判断是否为归档状态。
   *
   * @return 归档返回 {@code true}
   */
  public boolean isArchived() {
    return this == ARCHIVED;
  }
}
