package com.cimi.teams.mailbox.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link MailboxDomainRules} 与领域枚举单元测试。 */
class MailboxDomainRulesTest {

  @Test
  void shouldValidateFencingForStandardAndRenewCalls() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0, 0);
    LocalDateTime future = now.plusSeconds(30);
    LocalDateTime past = now.minusSeconds(1);

    assertThat(
            MailboxDomainRules.isFencingValid(
                "act1", 5L, "worker-1", future, "act1", 5L, now, false))
        .isTrue();
    assertThat(
            MailboxDomainRules.isFencingValid(
                "act1", 5L, "worker-1", future, "act1", 5L, now, true))
        .isTrue();

    // RenewLease 额外要求 expires_at >= now()
    assertThat(
            MailboxDomainRules.isFencingValid("act1", 5L, "worker-1", past, "act1", 5L, now, true))
        .isFalse();
    // 普通校验允许租约刚过期但尚未被接管（由 holder_worker_id & token 控制）
    assertThat(
            MailboxDomainRules.isFencingValid("act1", 5L, "worker-1", past, "act1", 5L, now, false))
        .isTrue();

    // token 不匹配、activation 不匹配、holder 为空均失败
    assertThat(
            MailboxDomainRules.isFencingValid(
                "act1", 6L, "worker-1", future, "act1", 5L, now, false))
        .isFalse();
    assertThat(
            MailboxDomainRules.isFencingValid(
                "act2", 5L, "worker-1", future, "act1", 5L, now, false))
        .isFalse();
    assertThat(MailboxDomainRules.isFencingValid("act1", 5L, null, future, "act1", 5L, now, false))
        .isFalse();
  }

  @Test
  void shouldCalculateExponentialBackoffWithCap() {
    assertThat(MailboxDomainRules.calculateRetryBackoff(1)).isEqualTo(Duration.ofSeconds(5));
    assertThat(MailboxDomainRules.calculateRetryBackoff(2)).isEqualTo(Duration.ofSeconds(10));
    assertThat(MailboxDomainRules.calculateRetryBackoff(3)).isEqualTo(Duration.ofSeconds(20));
    assertThat(MailboxDomainRules.calculateRetryBackoff(10)).isEqualTo(Duration.ofMinutes(5));
  }

  @Test
  void shouldEnforceConsumedSeqAdvancementRuleR19() {
    assertThat(MailboxDomainRules.shouldAdvanceConsumedSeq(ActivationStatus.SUCCEEDED, 10L, 15L))
        .isTrue();
    assertThat(MailboxDomainRules.shouldAdvanceConsumedSeq(ActivationStatus.YIELDED, 10L, 12L))
        .isTrue();
    assertThat(MailboxDomainRules.shouldAdvanceConsumedSeq(ActivationStatus.SUCCEEDED, 10L, 10L))
        .isFalse();
    assertThat(MailboxDomainRules.shouldAdvanceConsumedSeq(ActivationStatus.FAILED, 10L, 20L))
        .isFalse();
    assertThat(MailboxDomainRules.shouldAdvanceConsumedSeq(ActivationStatus.CANCELLED, 10L, 20L))
        .isFalse();
  }

  @Test
  void shouldAggregateAndPropagateChainDepthR25() {
    assertThat(MailboxDomainRules.aggregateChainDepth(List.of())).isZero();
    assertThat(MailboxDomainRules.aggregateChainDepth(List.of(0, 2, 1))).isEqualTo(2);
    assertThat(MailboxDomainRules.nextChainDepth(2)).isEqualTo(3);
    assertThat(MailboxDomainRules.nextChainDepth(-1)).isEqualTo(1);
  }

  @Test
  void shouldMapTerminalStreamFrameTypeR6() {
    assertThat(MailboxDomainRules.resolveTerminalStreamFrameType(ActivationStatus.SUCCEEDED, true))
        .isEqualTo(MailboxDomainRules.FRAME_STREAM_END);
    assertThat(MailboxDomainRules.resolveTerminalStreamFrameType(ActivationStatus.YIELDED, true))
        .isEqualTo(MailboxDomainRules.FRAME_STREAM_END);
    assertThat(MailboxDomainRules.resolveTerminalStreamFrameType(ActivationStatus.YIELDED, false))
        .isEqualTo(MailboxDomainRules.FRAME_STREAM_ABORT);
    assertThat(MailboxDomainRules.resolveTerminalStreamFrameType(ActivationStatus.FAILED, true))
        .isEqualTo(MailboxDomainRules.FRAME_STREAM_ABORT);
    assertThat(MailboxDomainRules.resolveTerminalStreamFrameType(ActivationStatus.CANCELLED, false))
        .isEqualTo(MailboxDomainRules.FRAME_STREAM_ABORT);
  }

  @Test
  void shouldBuildDeterministicMcpPostMessageDedupKeyR3() {
    String key1 = MailboxDomainRules.buildMcpPostMessageDedupKey("act1", "conv1", "hello world");
    String key2 = MailboxDomainRules.buildMcpPostMessageDedupKey("act1", "conv1", "hello world");
    String key3 = MailboxDomainRules.buildMcpPostMessageDedupKey("act1", "conv1", "different");

    assertThat(key1).startsWith("turn:act1:conv1:");
    assertThat(key1).isEqualTo(key2);
    assertThat(key1).isNotEqualTo(key3);
    String activation = "a".repeat(36);
    String conversation = "b".repeat(36);
    String compact =
        MailboxDomainRules.buildMcpPostMessageDedupKey(activation, conversation, "已核对");
    assertThat(compact.length()).isLessThanOrEqualTo(64);
    assertThat(compact)
        .isEqualTo(MailboxDomainRules.buildMcpPostMessageDedupKey(activation, conversation, "已核对"))
        .isNotEqualTo(
            MailboxDomainRules.buildMcpPostMessageDedupKey(activation, "c".repeat(36), "已核对"))
        .isNotEqualTo(
            MailboxDomainRules.buildMcpPostMessageDedupKey("d".repeat(36), conversation, "已核对"));
  }

  @Test
  void shouldRejectOutOfOrderOrTerminalStatusReport() {
    assertThat(MailboxDomainRules.shouldAcceptStatusReport("CLAIMED", 0, 1)).isTrue();
    assertThat(MailboxDomainRules.shouldAcceptStatusReport("RUNNING", 2, 2)).isFalse();
    assertThat(MailboxDomainRules.shouldAcceptStatusReport("RUNNING", 2, 1)).isFalse();
    assertThat(MailboxDomainRules.shouldAcceptStatusReport("SUCCEEDED", 2, 3)).isFalse();
  }

  @Test
  void shouldParseEnumsSafely() {
    assertThat(MailboxItemStatus.parse("LEASED")).contains(MailboxItemStatus.CLAIMED);
    assertThat(MailboxItemStatus.parse("DONE")).contains(MailboxItemStatus.DONE);
    assertThat(MailboxItemStatus.DONE.isTerminal()).isTrue();
    assertThat(ActivationStatus.YIELDED.isTerminal()).isTrue();
    assertThat(ActivationStatus.UNKNOWN.isInFlight()).isTrue();
    assertThat(YieldKind.parseOrDefault("YIELD_WAIT_EVENT")).isEqualTo(YieldKind.YIELD_WAIT_EVENT);
    assertThat(YieldKind.parseOrDefault("invalid")).isEqualTo(YieldKind.NONE);
  }
}
