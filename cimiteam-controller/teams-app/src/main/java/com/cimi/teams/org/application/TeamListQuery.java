package com.cimi.teams.org.application;

/**
 * 团队列表查询条件（TM-005）。
 *
 * @param projectId 按项目 ID 筛选（可选）
 * @param status 按状态筛选（可选）
 * @param scope 查询范围：{@code MINE}（默认）/ {@code MANAGED} / {@code PROJECT}
 * @param keyword 关键词（按名称/描述模糊匹配，可选）
 */
public record TeamListQuery(String projectId, String status, String scope, String keyword) {}
