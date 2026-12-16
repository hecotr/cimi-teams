package com.cimi.teams.im.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** {@link StreamTerminationMapper} 流式草稿终止映射表（R6）单元测试。 */
class StreamTerminationMapperTest {

  @Test
  void succeededMapsToStreamEndWithPostedFlag() {
    StreamTerminationResult posted =
        StreamTerminationMapper.map(ActivationTerminalState.SUCCEEDED, true, true);
    assertThat(posted.frameType()).isEqualTo(StreamFrameType.STREAM_END);
    assertThat(posted.posted()).isTrue();
    assertThat(posted.abortReason()).isNull();

    StreamTerminationResult notPostedWhenNoText =
        StreamTerminationMapper.map(ActivationTerminalState.SUCCEEDED, true, false);
    assertThat(notPostedWhenNoText.frameType()).isEqualTo(StreamFrameType.STREAM_END);
    assertThat(notPostedWhenNoText.posted()).isFalse();

    StreamTerminationResult notPostedWhenAutoPostDisabled =
        StreamTerminationMapper.map(ActivationTerminalState.SUCCEEDED, false, true);
    assertThat(notPostedWhenAutoPostDisabled.frameType()).isEqualTo(StreamFrameType.STREAM_END);
    assertThat(notPostedWhenAutoPostDisabled.posted()).isFalse();
  }

  @Test
  void yieldedWithTextMapsToStreamEndAndWithoutTextMapsToStreamAbort() {
    StreamTerminationResult yieldedWithText =
        StreamTerminationMapper.map(ActivationTerminalState.YIELDED, true, true);
    assertThat(yieldedWithText.frameType()).isEqualTo(StreamFrameType.STREAM_END);
    assertThat(yieldedWithText.posted()).isTrue();
    assertThat(yieldedWithText.abortReason()).isNull();

    StreamTerminationResult yieldedNoAutoPost =
        StreamTerminationMapper.map(ActivationTerminalState.YIELDED, false, true);
    assertThat(yieldedNoAutoPost.frameType()).isEqualTo(StreamFrameType.STREAM_END);
    assertThat(yieldedNoAutoPost.posted()).isFalse();

    StreamTerminationResult yieldedNoText =
        StreamTerminationMapper.map(ActivationTerminalState.YIELDED, true, false);
    assertThat(yieldedNoText.frameType()).isEqualTo(StreamFrameType.STREAM_ABORT);
    assertThat(yieldedNoText.posted()).isFalse();
    assertThat(yieldedNoText.abortReason()).isEqualTo(StreamAbortReason.YIELDED);
  }

  @Test
  void failedCancelledAndWorkerCrashMapToStreamAbortWithExactReasons() {
    StreamTerminationResult failed =
        StreamTerminationMapper.map(ActivationTerminalState.FAILED, true, true);
    assertThat(failed.frameType()).isEqualTo(StreamFrameType.STREAM_ABORT);
    assertThat(failed.abortReason()).isEqualTo(StreamAbortReason.FAILED);
    assertThat(failed.shouldPersistInterruptedMessage()).isTrue();

    StreamTerminationResult cancelledNoText =
        StreamTerminationMapper.map(ActivationTerminalState.CANCELLED, true, false);
    assertThat(cancelledNoText.frameType()).isEqualTo(StreamFrameType.STREAM_ABORT);
    assertThat(cancelledNoText.abortReason()).isEqualTo(StreamAbortReason.CANCELLED);
    assertThat(cancelledNoText.shouldPersistInterruptedMessage()).isFalse();

    StreamTerminationResult workerCrash =
        StreamTerminationMapper.map(ActivationTerminalState.WORKER_CRASHED, true, true);
    assertThat(workerCrash.frameType()).isEqualTo(StreamFrameType.STREAM_ABORT);
    assertThat(workerCrash.abortReason()).isEqualTo(StreamAbortReason.INTERRUPTED);
    assertThat(workerCrash.shouldPersistInterruptedMessage()).isTrue();
  }
}
