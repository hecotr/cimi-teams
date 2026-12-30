package com.cimi.teams.guard.infrastructure;

/**
 * 成员间往返轮次滑动时间窗计数器端口（AG-044）。
 *
 * <p>对齐 {@code phase1-db-schema.md §9.2}：往返计数器存放于 Redis 滑动时间窗内，不入库；接口化抽象便于单元测试直接 Mock。
 */
public interface PingPongCounterStore {

  /**
   * 在指定滑动时间窗内递增一次成员对交互计数并返回当前窗口内总次数。
   *
   * @param teamSessionId 协作会话 ID
   * @param memberPairKey 规范化后的无向成员对键（如 {@code m1:m2}）
   * @param windowSeconds 滑动时间窗长度（秒）
   * @return 递增后当前窗口内的往返轮次
   */
  long incrementAndGet(String teamSessionId, String memberPairKey, int windowSeconds);

  /**
   * 查询当前滑动时间窗内的往返轮次（只读不递增）。
   *
   * @param teamSessionId 协作会话 ID
   * @param memberPairKey 规范化后的无向成员对键
   * @param windowSeconds 滑动时间窗长度（秒）
   * @return 当前窗口内的往返轮次
   */
  long getCount(String teamSessionId, String memberPairKey, int windowSeconds);
}
