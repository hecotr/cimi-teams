package com.cimi.teams.project.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 项目生命周期状态枚举。
 *
 * <p>对应 {@code prj_project.status} 字段取值：{@code ACTIVE}、{@code DISABLED}、{@code ARCHIVED}。
 */
public enum ProjectStatus {

  /** 活跃状态，可正常编辑及管理成员与团队。 */
  ACTIVE,

  DISABLED,

  /** 已归档状态，只读，禁止修改信息或变更成员。 */
  ARCHIVED;

  /**
   * 判断当前状态是否为已归档。
   *
   * @return {@code true} 表示已归档
   */
  public boolean isArchived() {
    return this == ARCHIVED;
  }

  /**
   * 根据字符串编码解析项目状态（大小写不敏感）。
   *
   * @param code 状态编码
   * @return 对应的 {@link ProjectStatus}
   * @throws BizException 当编码为空或非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static ProjectStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "项目状态不能为空");
    }
    try {
      return ProjectStatus.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "无效的项目状态: " + code);
    }
  }
}
