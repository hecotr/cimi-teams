package com.cimi.teams.guard.api;

import com.cimi.teams.guard.domain.GuardViolationType;
import java.util.List;

/**
 * 防护模块跨模块对外门面契约（{@code @NamedInterface("api")}）。
 *
 * <p>供 {@code router}、{@code mailbox}、{@code ops} 等模块执行唤醒准入检查（链式深度 R25、成员往返阈值 AG-044、任务暂停/取消围栏
 * R27、团队并发准入 BG-007）、手动记录防护事件及查询团队防护事件历史。
 */
public interface GuardFacade {

  /** 团队并发防护的持久化规则编码，供调度侧记录真实排队事件。 */
  String CONCURRENCY_RULE = GuardViolationType.CONCURRENCY_LIMIT_EXCEEDED.dbRuleCode();

  /**
   * 校验本次 Agent 唤醒是否通过全部防护门禁。
   *
   * @param command 准入校验命令
   * @return 准入判定结果（被拦截时自动落库 {@code gd_guard_event}，并在超限时创建 {@code GUARD_CONTINUE} 待办）
   */
  GuardCheckResultDto checkWakeupAdmission(GuardCheckCommand command);

  /**
   * 显式记录一条防护拦截或告警事件并发布 {@link GuardViolatedEvent}。
   *
   * @param teamId 所属团队 ID
   * @param teamSessionId 所属协作会话 ID
   * @param rule 命中规则编码
   * @param action 动作（{@code BLOCK}/{@code WARN}/{@code DEFER}，排队等待使用 {@code DEFER}）
   * @param subjectJson 上下文详情 JSON
   * @param todoId 可选关联待办 ID
   * @return 已持久化的防护事件 DTO
   */
  GuardEventDto recordGuardViolation(
      String teamId,
      String teamSessionId,
      String rule,
      String action,
      String subjectJson,
      String todoId);

  /**
   * 按时间倒序查询指定团队最近的防护拦截事件列表。
   *
   * @param teamId 团队 ID
   * @param limit 返回条数上限（默认 50，最大 200）
   * @return 防护事件列表
   */
  List<GuardEventDto> listGuardEvents(String teamId, int limit);
}
