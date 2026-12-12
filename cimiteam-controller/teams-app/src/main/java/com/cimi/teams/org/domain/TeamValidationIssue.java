package com.cimi.teams.org.domain;

/**
 * 团队配置校验问题条目（TM-030）。
 *
 * @param level 问题级别（{@code ERROR} / {@code WARN}）
 * @param code 问题编码（如 {@code NO_HUMAN_MEMBER}、{@code NO_LEADER}、{@code AGENT_NO_RESPONSIBILITY}）
 * @param memberId 关联成员 ID（团队级问题时可为 {@code null}）
 * @param message 面向用户的中文提示
 */
public record TeamValidationIssue(String level, String code, String memberId, String message) {

  /** 阻断级错误：存在该级别问题时配置校验不通过。 */
  public static final String LEVEL_ERROR = "ERROR";

  /** 警告级提示：不阻断发布，但建议补齐配置。 */
  public static final String LEVEL_WARN = "WARN";

  /**
   * 构造阻断级校验错误。
   *
   * @param code 错误编码
   * @param memberId 关联成员 ID（可为空）
   * @param message 错误说明
   * @return 问题条目
   */
  public static TeamValidationIssue error(String code, String memberId, String message) {
    return new TeamValidationIssue(LEVEL_ERROR, code, memberId, message);
  }

  /**
   * 构造警告级校验提示。
   *
   * @param code 警告编码
   * @param memberId 关联成员 ID（可为空）
   * @param message 警告说明
   * @return 问题条目
   */
  public static TeamValidationIssue warn(String code, String memberId, String message) {
    return new TeamValidationIssue(LEVEL_WARN, code, memberId, message);
  }
}
