package com.cimi.teams.budget.api;

/**
 * 预算与用量账本模块对外门面（BG-003、BG-004、BG-007、R7）。
 *
 * <p>供执行引擎与摘要任务在 Activation / Fast Path 结束时记账，并供前端与预算守卫按团队或根任务汇总消耗。
 */
public interface BudgetFacade {

  /**
   * 写入一条用量账本记录（支持 R7 {@code activeExecMs} 字段）。
   *
   * @param command 消耗记账命令
   * @return 持久化后的账本明细 DTO
   */
  UsageLedgerDto recordUsage(RecordUsageCommand command);

  /**
   * 按团队维度汇总用量消耗（Token、Turn 次数、总耗时与活跃执行时长）。
   *
   * @param teamId 团队 ID
   * @return 团队用量汇总 DTO
   */
  UsageSummaryDto summarizeTeamUsage(String teamId);

  /**
   * 按根任务维度汇总用量消耗（Token、Turn 次数、总耗时与活跃执行时长）。
   *
   * @param rootTaskId 根任务 ID
   * @return 任务用量汇总 DTO
   */
  UsageSummaryDto summarizeTaskUsage(String rootTaskId);

  record Consumption(long turns, long activeMs, long tokens) {}

  Consumption consumption(java.util.List<String> teams, java.time.LocalDateTime since);

  boolean schedulingBlocked(String teamId, String rootTaskId);
}
