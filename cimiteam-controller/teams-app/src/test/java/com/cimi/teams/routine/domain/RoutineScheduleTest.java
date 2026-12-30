package com.cimi.teams.routine.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class RoutineScheduleTest {
  private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

  @Test
  void nextWindowRespectsWeekendsAndIsStrictlyAfterTheCurrentBoundary() {
    var weekdays = new RoutineSchedule("工作日", LocalTime.of(9, 0), SHANGHAI);
    var friday = Instant.parse("2026-01-02T01:00:00Z");
    assertThat(weekdays.next(friday.minusMillis(1))).isEqualTo(friday);
    assertThat(weekdays.next(friday)).isEqualTo("2026-01-05T01:00:00Z");
    var weekly = new RoutineSchedule("每周五", LocalTime.of(9, 0), SHANGHAI);
    assertThat(weekly.next(friday)).isEqualTo("2026-01-09T01:00:00Z");
  }

  @Test
  void localTimesInDstGapsAdvanceAndRepeatedTimesFireOnlyOnce() {
    var zone = ZoneId.of("America/New_York");
    var forward = new RoutineSchedule("每天", LocalTime.of(2, 30), zone);
    assertThat(forward.next(Instant.parse("2026-03-08T00:00:00Z")))
        .isEqualTo("2026-03-08T07:30:00Z");
    var backward = new RoutineSchedule("每天", LocalTime.of(1, 30), zone);
    var first = backward.next(Instant.parse("2026-11-01T00:00:00Z"));
    assertThat(first).isEqualTo("2026-11-01T05:30:00Z");
    assertThat(backward.next(first)).isEqualTo("2026-11-02T06:30:00Z");
  }

  @Test
  void missedPolicyAdvancesWithoutGeneratingAnUnboundedBacklogInOneTick() {
    var schedule = new RoutineSchedule("每天", LocalTime.of(9, 0), SHANGHAI);
    Instant first = Instant.parse("2026-01-01T01:00:00Z");
    Instant now = Instant.parse("2026-01-04T10:00:00Z");
    var all = schedule.due(first, now, "全部补跑");
    assertThat(all.at()).isEqualTo(first);
    assertThat(all.next()).isEqualTo("2026-01-02T01:00:00Z");
    var latest = schedule.due(first, now, "仅补跑最近一次");
    assertThat(latest.at()).isEqualTo("2026-01-04T01:00:00Z");
    assertThat(latest.next()).isEqualTo("2026-01-05T01:00:00Z");
    assertThat(latest.skip()).isFalse();
    assertThat(schedule.due(first, now, "跳过").skip()).isTrue();
    assertThat(schedule.due(first, first.plusSeconds(5), "跳过").skip()).isFalse();
    assertThatThrownBy(() -> schedule.due(first, first.minusSeconds(1), "跳过"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
