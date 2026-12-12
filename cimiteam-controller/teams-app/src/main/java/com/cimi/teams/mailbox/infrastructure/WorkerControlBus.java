package com.cimi.teams.mailbox.infrastructure;

import com.cimi.teams.mailbox.api.ControlCommandDto;

/**
 * Worker 控制命令路由总线抽象（基于 Redis 频道 {@code ctl:worker:{workerId}}，R17）。
 *
 * <p>支持跨实例经 Redis Pub/Sub 路由到持有对应 Worker {@code WatchControls} gRPC 流的实例，同时支持本地注册与取消注册监听器，便于单元测试
 * mock。
 */
public interface WorkerControlBus {

  /** Redis 控制频道前缀。 */
  String CHANNEL_PREFIX = "ctl:worker:";

  /**
   * 构造指定 Worker 对应的 Redis 控制频道名。
   *
   * @param workerId Worker ID
   * @return 频道名 {@code ctl:worker:{workerId}}
   */
  static String channelFor(String workerId) {
    return CHANNEL_PREFIX + workerId;
  }

  /**
   * 向指定 Worker 发布控制命令（经 Redis 频道跨实例广播并投递给目标监听器）。
   *
   * @param command 控制命令 DTO
   */
  void publish(ControlCommandDto command);

  /**
   * 为指定 Worker 注册本地控制命令监听器（返回句柄用于取消订阅）。
   *
   * @param workerId Worker ID
   * @param listener 监听器
   * @return 取消订阅回调
   */
  AutoCloseable subscribe(String workerId, ControlCommandListener listener);
}
