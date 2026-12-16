package com.cimi.teams.platform.core.context;

/**
 * 请求入口来源枚举。
 *
 * <p>标识当前 {@link RequestContext} 由哪一类接入通道初始化，供鉴权、限流、审计与观测使用。
 */
public enum EntrySource {

  /** HTTP REST 接口入口。 */
  WEB,

  /** WebSocket 长连接入口。 */
  WS,

  /** Agent MCP Tools 入口。 */
  MCP,

  /** Worker gRPC 入口。 */
  GRPC,

  /** Kafka 消息消费入口。 */
  MQ,

  /** 持久化定时任务调度入口。 */
  SCHEDULER
}
