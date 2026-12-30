package com.cimi.teams.org.domain;

import java.util.List;

/**
 * 团队配置校验结果值对象（TM-030）。
 *
 * @param valid 是否通过校验（不存在 {@code ERROR} 级问题时为 {@code true}）
 * @param issues 校验发现的问题列表（不可变拷贝）
 */
public record TeamValidationResult(boolean valid, List<TeamValidationIssue> issues) {

  /** 紧凑构造器：确保问题列表不可变且非空。 */
  public TeamValidationResult {
    issues = issues == null ? List.of() : List.copyOf(issues);
  }
}
