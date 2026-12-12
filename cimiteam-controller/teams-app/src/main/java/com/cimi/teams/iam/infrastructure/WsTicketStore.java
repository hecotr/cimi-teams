package com.cimi.teams.iam.infrastructure;

import com.cimi.teams.iam.domain.WsTicket;
import java.time.Duration;
import java.util.Optional;

/**
 * WebSocket 一次性连接票据存储端口。
 *
 * <p>默认实现 {@link RedisWsTicketStore} 基于 Redis 原子操作保证单次消费，单测可直接 mock 本接口。
 */
public interface WsTicketStore {

  /**
   * 持久化一次性票据并设置过期时间。
   *
   * @param ticket 票据值对象
   * @param ttl 过期时长
   */
  void save(WsTicket ticket, Duration ttl);

  /**
   * 原子读取并删除票据，确保同一票据仅可被成功核销一次。
   *
   * @param ticket 票据字符串
   * @return 对应的用户 ID，不存在或已过期时返回 {@link Optional#empty()}
   */
  Optional<String> consumeAtomically(String ticket);
}
