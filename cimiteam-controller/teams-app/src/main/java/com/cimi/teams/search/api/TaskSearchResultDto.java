package com.cimi.teams.search.api;

import java.util.List;

/**
 * 团队任务搜索结果 DTO（SR-003）。
 *
 * @param teamId 所属团队 ID
 * @param keyword 规范化后的查询关键词
 * @param items 命中的任务列表
 * @param totalMatched 命中任务总数（截断前）
 */
public record TaskSearchResultDto(
    String teamId, String keyword, List<TaskSearchItemDto> items, int totalMatched) {}
