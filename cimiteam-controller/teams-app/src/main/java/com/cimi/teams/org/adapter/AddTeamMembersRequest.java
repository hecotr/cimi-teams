package com.cimi.teams.org.adapter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 批量添加团队成员请求体（{@code POST /api/v1/teams/{id}/members}）。
 *
 * @param members 待添加成员列表
 */
public record AddTeamMembersRequest(
    @NotEmpty(message = "待添加成员列表不能为空") List<@Valid MemberItem> members) {

  /**
   * 单个待添加成员项。
   *
   * @param type 成员类型（{@code HUMAN} / {@code AGENT}）
   * @param userId 真人用户 ID
   * @param agentDefinitionId Agent 定义 ID
   * @param displayName 团队内显示名
   * @param teamRole 团队角色
   * @param responsibility 职责说明
   */
  public record MemberItem(
      @NotBlank(message = "成员类型不能为空") String type,
      String userId,
      String agentDefinitionId,
      @Size(max = 64, message = "成员显示名长度不能超过 64") String displayName,
      String teamRole,
      @Size(max = 2000, message = "成员职责说明长度不能超过 2000") String responsibility) {}
}
