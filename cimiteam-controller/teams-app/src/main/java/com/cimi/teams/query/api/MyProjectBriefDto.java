package com.cimi.teams.query.api;

/**
 * 个人工作台项目摘要 DTO（PW-001）。
 *
 * @param projectId 项目 ID
 * @param code 项目编码
 * @param name 项目名称
 * @param status 项目状态
 * @param teamCount 项目下团队总数
 */
public record MyProjectBriefDto(
    String projectId, String code, String name, String status, long teamCount) {}
