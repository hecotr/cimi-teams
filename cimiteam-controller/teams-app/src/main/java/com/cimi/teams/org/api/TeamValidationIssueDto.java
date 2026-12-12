package com.cimi.teams.org.api;

/**
 * 团队配置校验问题 DTO（TM-030）。
 *
 * @param level 问题级别（{@code ERROR} / {@code WARN}）
 * @param code 问题编码
 * @param memberId 关联成员 ID（团队级问题时为 {@code null}）
 * @param message 问题说明
 */
public record TeamValidationIssueDto(String level, String code, String memberId, String message) {}
