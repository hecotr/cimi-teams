package com.cimi.teams.routine.application;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.routine.domain.RoutineSchedule;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.regex.Pattern;

public record RoutineSpec(
    String title,
    String goal,
    String executor,
    String teamId,
    String agentMemberId,
    String trigger,
    String period,
    String time,
    String zone,
    String condition,
    String ref,
    String auth,
    int budget,
    String action,
    String continueId,
    String overlap,
    String notification,
    int retry,
    int cooldown,
    String missed) {
  private static final Pattern THRESHOLD =
      Pattern.compile("^(.{1,100}?)\\s*(>=|<=|>|<|=)\\s*(-?\\d{1,14}(?:\\.\\d{1,8})?)$");

  static BizException invalid(String msg) {
    return new BizException(CommonErrorCode.COMMON_4000, msg);
  }

  static void checkText(String value, int max) {
    if (value == null || value.isBlank() || value.length() > max) throw invalid("请检查自动化字段长度和必填项");
  }

  RoutineSchedule schedule() {
    try {
      checkText(period, 8);
      checkText(time, 5);
      checkText(zone, 64);
      if (time.length() != 5) throw invalid("请使用 HH:mm 时间");
      return new RoutineSchedule(period, LocalTime.parse(time), ZoneId.of(zone));
    } catch (DateTimeException | IllegalArgumentException e) {
      throw invalid("周期、时区或时间无效");
    }
  }

  private void option(String value, String... choices) {
    if (value == null || !Set.of(choices).contains(value)) throw invalid("自动化选项无效");
  }

  void validate() {
    checkText(title, 120);
    checkText(goal, 2000);
    checkText(teamId, 64);
    checkText(executor, 64);
    if (ref != null && ref.length() > 500) throw invalid("引用来源过长");
    option(trigger, "定时", "事件", "依赖", "条件", "指标", "手动");
    option(auth, "A0", "A1", "A2");
    option(action, "只记录", "只提醒我", "创建独立任务", "续办已有任务");
    option(overlap, "跳过", "排队", "允许并行");
    option(notification, "仅异常与待决策", "每次结束", "仅预算异常");
    option(missed, "仅补跑最近一次", "跳过", "全部补跑");
    if (budget < 1 || retry < 0 || retry > 5 || cooldown < 0 || cooldown > 1440)
      throw invalid("预算、重试次数或冷却时间无效");
    if (trigger.equals("定时")) schedule();
    else if (!trigger.equals("手动")) checkText(condition, 192);
    if (trigger.equals("指标") && !THRESHOLD.matcher(condition).matches())
      throw invalid("请使用“反馈数量 >= 20”格式的指标");
    if (trigger.equals("依赖")) checkText(condition, 64);
    if (action.equals("续办已有任务")) checkText(continueId, 64);
  }

  boolean matches(String signal, BigDecimal value) {
    if (!trigger.equals("指标")) return condition.equals(signal);
    var match = THRESHOLD.matcher(condition);
    if (!match.matches() || !match.group(1).trim().equals(signal) || value == null) return false;
    int cmp = value.compareTo(new BigDecimal(match.group(3)));
    return switch (match.group(2)) {
      case ">=" -> cmp >= 0;
      case "<=" -> cmp <= 0;
      case ">" -> cmp > 0;
      case "<" -> cmp < 0;
      default -> cmp == 0;
    };
  }
}
