package com.cimi.teams.im.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** {@link UnreadCalculator} 未读 99 上限与 R9 已读游标规则单元测试。 */
class UnreadCalculatorTest {

  @Test
  void calculateUnreadRespects99CapAndOverflowFlag() {
    UnreadCount zero = UnreadCalculator.calculateUnread(10, 10);
    assertThat(zero.count()).isZero();
    assertThat(zero.overflow()).isFalse();

    UnreadCount negativeClamped = UnreadCalculator.calculateUnread(5, 12);
    assertThat(negativeClamped.count()).isZero();
    assertThat(negativeClamped.overflow()).isFalse();

    UnreadCount exactCap = UnreadCalculator.calculateUnread(109, 10);
    assertThat(exactCap.count()).isEqualTo(99);
    assertThat(exactCap.overflow()).isFalse();

    UnreadCount overflow = UnreadCalculator.calculateUnread(110, 10);
    assertThat(overflow.count()).isEqualTo(99);
    assertThat(overflow.overflow()).isTrue();
  }

  @Test
  void capCountRespects99LimitAndNegativeFloor() {
    assertThat(UnreadCalculator.capCount(-5)).isEqualTo(new UnreadCount(0, false));
    assertThat(UnreadCalculator.capCount(99)).isEqualTo(new UnreadCount(99, false));
    assertThat(UnreadCalculator.capCount(100)).isEqualTo(new UnreadCount(99, true));
  }

  @Test
  void clampReportedReadSeqPreventsRollbackAndOvershoot() {
    // 正常推进
    assertThat(UnreadCalculator.clampReportedReadSeq(10, 25, 30)).isEqualTo(25);
    // 防回退：上报值小于旧值时保留旧值
    assertThat(UnreadCalculator.clampReportedReadSeq(25, 12, 30)).isEqualTo(25);
    // 防越界：上报值大于会话 lastSeq 时钳位到 lastSeq
    assertThat(UnreadCalculator.clampReportedReadSeq(10, 999, 30)).isEqualTo(30);
    // 旧值异常大于 lastSeq 时也钳位到 lastSeq
    assertThat(UnreadCalculator.clampReportedReadSeq(50, 40, 30)).isEqualTo(30);
  }

  @Test
  void advanceSenderCursorTakesGreatest() {
    assertThat(UnreadCalculator.advanceSenderCursor(10, 11)).isEqualTo(11);
    assertThat(UnreadCalculator.advanceSenderCursor(20, 11)).isEqualTo(20);
  }

  @Test
  void effectiveMinSeqAppliesSinceJoinFloor() {
    assertThat(UnreadCalculator.effectiveMinVisibleSeq(HistoryVisibility.ALL, 50)).isZero();
    assertThat(UnreadCalculator.effectiveMinVisibleSeq(HistoryVisibility.SINCE_JOIN, 50))
        .isEqualTo(50);
  }
}
