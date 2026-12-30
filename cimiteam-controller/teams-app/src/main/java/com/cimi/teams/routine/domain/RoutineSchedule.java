package com.cimi.teams.routine.domain;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;

/** Each local calendar date has at most one window, including DST overlaps. */
public record RoutineSchedule(String period, LocalTime time, ZoneId zone) {
  private static final Set<String> PERIODS =
      Set.of("每天", "工作日", "每周一", "每周二", "每周三", "每周四", "每周五", "每周六", "每周日");

  public RoutineSchedule {
    if (!PERIODS.contains(period)) throw new IllegalArgumentException("周期无效");
  }

  private Instant find(Instant from, int direction) {
    var day = from.atZone(zone).toLocalDate();
    for (int i = 0; i < 8; i++, day = day.plusDays(direction)) {
      int n = day.getDayOfWeek().getValue();
      if (!period.equals("每天")
          && !(period.equals("工作日") && n <= 5)
          && !period.equals("每周" + "一二三四五六日".charAt(n - 1))) continue;
      Instant candidate = day.atTime(time).atZone(zone).toInstant();
      if (candidate.isAfter(from) == (direction > 0)) return candidate;
    }
    throw new IllegalStateException("找不到下一个运行窗口");
  }

  public Instant next(Instant after) {
    return find(after, 1);
  }

  public record Window(Instant at, Instant next, boolean skip) {}

  public Window due(Instant first, Instant now, String missed) {
    if (first.isAfter(now)) throw new IllegalArgumentException("尚未到达运行时间");
    Instant slot = missed.equals("全部补跑") ? first : find(now, -1);
    return new Window(slot, next(slot), missed.equals("跳过") && slot.plusSeconds(60).isBefore(now));
  }
}
