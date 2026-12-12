package com.cimi.teams.project.application;

/**
 * 我参与的项目列表查询条件（PRJ-003）。
 *
 * @param status 可选项目状态筛选（{@code ACTIVE} / {@code ARCHIVED}）
 * @param keyword 可选关键词筛选（匹配项目名称或编码）
 */
public record ProjectListQuery(String status, String keyword) {}
