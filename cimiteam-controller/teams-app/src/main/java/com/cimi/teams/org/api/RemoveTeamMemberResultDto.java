package com.cimi.teams.org.api;

import java.util.List;

/**
 * 移除团队成员结果 DTO（TM-022）。
 *
 * @param removed 是否已移除
 * @param memberId 被移除的成员 ID
 * @param pendingTaskIds 关联的未完成任务 ID 列表（供前端提示转交）
 * @param pendingTodoIds 关联的未处理待办 ID 列表（供前端提示转交）
 */
public record RemoveTeamMemberResultDto(
    boolean removed, String memberId, List<String> pendingTaskIds, List<String> pendingTodoIds) {

  /** 紧凑构造器：防御性拷贝。 */
  public RemoveTeamMemberResultDto {
    pendingTaskIds = pendingTaskIds == null ? List.of() : List.copyOf(pendingTaskIds);
    pendingTodoIds = pendingTodoIds == null ? List.of() : List.copyOf(pendingTodoIds);
  }
}
