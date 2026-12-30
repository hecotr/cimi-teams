package com.cimi.teams.router.api;

import java.util.List;

/**
 * 路由模块跨模块对外门面契约（{@code @NamedInterface("api")}）。
 *
 * <p>供 {@code im}、{@code mailbox}、{@code ops} 等模块触发确定性消息路由并查询会话路由决策历史。
 */
public interface RouterFacade {

  /**
   * 对指定消息执行确定性规则路由与 Guard 准入校验，落库 {@code rt_route_decision} 并发布 {@link RouteDecidedEvent}。
   *
   * <p>按 {@code messageId} 幂等：重复调用同一消息直接返回已有决策记录。
   *
   * @param command 消息路由命令
   * @return 路由决策 DTO
   */
  RouteDecisionDto routeMessage(RouteMessageCommand command);

  /**
   * 按时间倒序查询指定会话最近的路由决策历史。
   *
   * @param conversationId IM 会话 ID
   * @param limit 返回条数上限（默认 50，最大 200）
   * @return 路由决策列表
   */
  List<RouteDecisionDto> listRouteDecisions(String conversationId, int limit);
}
