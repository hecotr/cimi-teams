package com.cimi.teams.project.application;

/**
 * 批量添加项目成员单项（PRJ-006）。
 *
 * @param userId 待加入的用户 ID
 * @param role 项目角色编码（为空时默认 {@code MEMBER}）
 */
public record AddProjectMemberItem(String userId, String role) {}
