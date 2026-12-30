package com.cimi.teams.im.domain;

import java.util.Objects;

/**
 * Activation 终态到流式草稿终结帧的权威映射器（{@code phase1-api.md §17.4} R6）。
 *
 * <p>纯 Java 领域服务，无外部框架依赖。
 */
public final class StreamTerminationMapper {

  private StreamTerminationMapper() {}

  /**
   * 按 R6 终止映射表计算应发送的终结帧与正式消息落库策略。
   *
   * @param terminalState Activation 终态或宕机对账场景
   * @param autoPostOutput 是否开启自动发布正式输出
   * @param hasText 草稿是否包含非空文本
   * @return 终止映射结果
   */
  public static StreamTerminationResult map(
      ActivationTerminalState terminalState, boolean autoPostOutput, boolean hasText) {
    Objects.requireNonNull(terminalState, "terminalState must not be null");
    return switch (terminalState) {
      case SUCCEEDED ->
          new StreamTerminationResult(
              StreamFrameType.STREAM_END, autoPostOutput && hasText, null, false);
      case YIELDED -> {
        if (hasText) {
          yield new StreamTerminationResult(
              StreamFrameType.STREAM_END, autoPostOutput, null, false);
        }
        yield new StreamTerminationResult(
            StreamFrameType.STREAM_ABORT, false, StreamAbortReason.YIELDED, false);
      }
      case FAILED ->
          new StreamTerminationResult(
              StreamFrameType.STREAM_ABORT, false, StreamAbortReason.FAILED, hasText);
      case CANCELLED ->
          new StreamTerminationResult(
              StreamFrameType.STREAM_ABORT, false, StreamAbortReason.CANCELLED, hasText);
      case WORKER_CRASHED ->
          new StreamTerminationResult(
              StreamFrameType.STREAM_ABORT, false, StreamAbortReason.INTERRUPTED, hasText);
    };
  }
}
