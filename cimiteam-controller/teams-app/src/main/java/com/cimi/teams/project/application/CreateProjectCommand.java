package com.cimi.teams.project.application;

/**
 * 新建项目命令（PRJ-001）。
 *
 * @param code 项目编码
 * @param name 项目名称
 * @param description 项目描述（可选）
 * @param externalRef 外部系统引用（可选，二期预留）
 */
public record CreateProjectCommand(
    String code, String name, String description, String externalRef) {}
