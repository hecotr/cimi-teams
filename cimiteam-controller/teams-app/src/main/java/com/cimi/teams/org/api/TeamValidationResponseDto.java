package com.cimi.teams.org.api;

import java.util.List;

/**
 * 团队配置校验响应 DTO（TM-030）。
 *
 * @param valid 是否通过校验
 * @param issues 校验问题列表
 */
public record TeamValidationResponseDto(boolean valid, List<TeamValidationIssueDto> issues) {

  /** 紧凑构造器：保障列表不可变。 */
  public TeamValidationResponseDto {
    issues = issues == null ? List.of() : List.copyOf(issues);
  }
}
