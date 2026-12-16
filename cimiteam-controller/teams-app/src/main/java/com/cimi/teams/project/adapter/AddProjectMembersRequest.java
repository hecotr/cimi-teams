package com.cimi.teams.project.adapter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 批量添加项目成员 HTTP 请求体（{@code POST /api/v1/projects/{id}/members}）。
 *
 * @param members 待添加成员列表
 */
public record AddProjectMembersRequest(
    @NotEmpty(message = "待添加成员列表不能为空") List<@Valid MemberItem> members) {

  /**
   * 单个待添加成员条目。
   *
   * @param userId 用户 ID
   * @param role 项目角色编码（默认 {@code MEMBER}）
   */
  public record MemberItem(@NotBlank(message = "userId 不能为空") String userId, String role) {}
}
