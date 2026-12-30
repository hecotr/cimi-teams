package com.cimi.teams.mailbox.api;

import java.util.List;
import java.util.Map;

/**
 * Activation 详情响应 DTO（对应 {@code GET /api/v1/activations/{id}}，R23）。
 *
 * <p>{@code timeline} 按状态日志顺序排列，{@code toolCalls} 按轮次和事件序号排列，无明细时回退到草稿快照，{@code
 * permissionDecisions} 取自权限决策记录。
 *
 * @param activation Activation 主体投影
 * @param timeline 状态时间线
 * @param toolCalls 工具调用摘要列表
 * @param permissionDecisions 权限决策摘要列表
 * @param triggers 触发本次执行的待办条目列表
 */
public record ActivationDetailDto(
    ActivationDto activation,
    List<ActivationTimelineEntryDto> timeline,
    List<Map<String, Object>> toolCalls,
    List<Map<String, Object>> permissionDecisions,
    List<MailboxItemDto> triggers,
    String participationMode,
    List<String> allowedTools) {
  public ActivationDetailDto(
      ActivationDto activation,
      List<ActivationTimelineEntryDto> timeline,
      List<Map<String, Object>> toolCalls,
      List<Map<String, Object>> permissionDecisions,
      List<MailboxItemDto> triggers) {
    this(activation, timeline, toolCalls, permissionDecisions, triggers, "COLLABORATE", List.of());
  }
}
