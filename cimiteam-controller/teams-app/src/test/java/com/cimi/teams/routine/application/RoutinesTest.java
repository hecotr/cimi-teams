package com.cimi.teams.routine.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.routine.application.Routines.Change;
import com.cimi.teams.routine.application.Routines.Draft;
import com.cimi.teams.routine.application.Routines.Receipt;
import com.cimi.teams.routine.application.Routines.Rule;
import com.cimi.teams.routine.application.Routines.Run;
import com.cimi.teams.routine.application.Routines.Trigger;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class RoutinesTest {
  private final RoutineStore store = mock(RoutineStore.class);
  private final RoutineTasks tasks = mock(RoutineTasks.class);
  private final Routines service =
      new Routines(store, tasks, mock(PlatformTransactionManager.class));

  private RoutineSpec spec(String trigger, String condition) {
    return new RoutineSpec(
        "售后复核",
        "检查退款工单",
        "bot",
        "team",
        "member",
        trigger,
        "每天",
        "09:00",
        "Asia/Shanghai",
        condition,
        "",
        "A1",
        60,
        "创建独立任务",
        null,
        "排队",
        "仅异常与待决策",
        1,
        0,
        "仅补跑最近一次");
  }

  private Rule rule(String status, RoutineSpec spec) {
    var rule = new Rule("rule", "project", "owner", "client-key", spec, status, 2, null);
    when(store.lock("rule")).thenReturn(rule);
    return rule;
  }

  private Run pending(int attempts) {
    Run run =
        new Run(
            "run",
            2,
            "事件触发",
            "event",
            "创建独立任务",
            "owner",
            "排队中",
            null,
            "",
            attempts,
            Instant.EPOCH,
            Instant.EPOCH);
    when(store.pending()).thenReturn(List.of(new RoutineStore.Pending("rule", "run")));
    when(store.run("rule", "run")).thenReturn(run);
    return run;
  }

  @Test
  void cannotFireDraftsOrPausedRulesOrImpersonateTheOwner() {
    var request = new Trigger(2, "manual", "one", null, null, null);
    for (String status : List.of("草稿", "已暂停", "已归档")) {
      rule(status, spec("手动", ""));
      assertThatThrownBy(() -> service.trigger("project", "owner", "rule", request))
          .isInstanceOf(BizException.class);
    }
    rule("已启用", spec("手动", ""));
    assertThatThrownBy(() -> service.trigger("project", "other", "rule", request))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> service.trigger("other", "owner", "rule", request))
        .isInstanceOf(BizException.class);
    verify(store, never()).reserve(any(), any(), any(), any(), any(), any(), any());
  }

  @Test
  void explicitActivationComputesNextTimeAndAnyEditRevokesAuthorization() {
    var spec = spec("定时", "");
    var draft = rule("草稿", spec);
    service.change("project", "owner", "rule", new Change("已启用", 2));
    verify(store).change(eq(draft), eq(spec), eq("已启用"), any(Instant.class));
    var active = rule("已启用", spec);
    service.save("project", "owner", "rule", new Draft("client-key", 2, spec));
    verify(store).change(active, spec, "草稿", null);
  }

  @Test
  void duplicateEventsReturnOriginalReceiptWithoutDispatchingAnotherTask() {
    var rule = rule("已启用", spec("事件", "工单升级"));
    when(store.reserve(
            eq(rule), eq("event:one"), eq("事件触发"), eq("one"), eq("owner"), any(), eq("")))
        .thenReturn(new Receipt("run", true));
    var result =
        service.trigger(
            "project", "owner", "rule", new Trigger(2, "event", " one ", "工单升级", null, null));
    assertThat(result).isEqualTo(new Receipt("run", true));
    verify(tasks, never()).dispatch(any(), any(), any());
  }

  @Test
  void staleVersionsAndUnmatchedConditionsAreRejectedBeforeCreatingReceipts() {
    rule("已启用", spec("依赖", "task"));
    when(tasks.dependency(any())).thenReturn("task@12");
    assertThatThrownBy(
            () ->
                service.trigger(
                    "project",
                    "owner",
                    "rule",
                    new Trigger(2, "event", "task@11", null, null, null)))
        .hasMessageContaining("版本");
    rule("已启用", spec("事件", "工单升级"));
    assertThatThrownBy(
            () ->
                service.trigger(
                    "project", "owner", "rule", new Trigger(1, "event", "one", "工单升级", null, null)))
        .hasMessageContaining("变更");
    assertThatThrownBy(
            () ->
                service.trigger(
                    "project", "owner", "rule", new Trigger(2, "event", "one", "已处理", null, null)))
        .hasMessageContaining("不匹配");
    verify(store, never()).reserve(any(), any(), any(), any(), any(), any(), any());
  }

  @Test
  void metricsUseExactDecimalComparisonsWithoutEvaluatingExpressions() {
    var metric = spec("指标", "退款率 >= 4.2");
    metric.validate();
    assertThat(metric.matches("退款率", new BigDecimal("4.20"))).isTrue();
    assertThat(metric.matches("退款率", new BigDecimal("4.1999"))).isFalse();
    assertThat(metric.matches("退款额", new BigDecimal("5"))).isFalse();
    assertThatThrownBy(() -> spec("指标", "任意表达式").validate()).isInstanceOf(BizException.class);
  }

  @Test
  void revokedAccessStopsAnAlreadyQueuedRunWithoutRetries() {
    rule("已启用", spec("事件", "工单升级"));
    Run run = pending(0);
    when(tasks.authorize(any(), any(), any()))
        .thenThrow(new BizException(CommonErrorCode.COMMON_4030, "授权已撤销"));
    service.tick(Instant.now());
    verify(tasks, never()).dispatch(any(), any(), any());
    verify(store).finish(run, "失败", "授权已撤销", null, 1, null);
  }

  @Test
  void overlappingRunsWaitForThePreviousTaskToFinish() {
    var rule = rule("已启用", spec("事件", "工单升级"));
    Run run = pending(0);
    when(store.assigned(rule)).thenReturn(List.of("previous"));
    when(tasks.closed("previous")).thenReturn("").thenReturn("已完成");
    service.tick(Instant.now());
    verify(store).finish(eq(run), eq("排队中"), anyString(), isNull(), eq(0), any(Instant.class));
    verify(tasks, never()).dispatch(any(), any(), any());
    when(tasks.dispatch(rule, run, null)).thenReturn("current");
    service.tick(Instant.now());
    verify(store).closeTasks("previous", "已完成");
    verify(store).finish(eq(run), eq("执行中"), anyString(), eq("current"), eq(1), isNull());
  }

  @Test
  void completedUpstreamRecordsItsExactVersionWhileCancelledTasksNeverTriggerWork() {
    var facade = mock(TaskFacade.class);
    var listener = new RoutineTaskEvents(facade, store);
    var event =
        TaskStatusChangedEvent.of(
            "upstream", "upstream", "team", "thread", "IN_REVIEW", "COMPLETED", null, "owner");
    var rule = rule("已启用", spec("依赖", "upstream"));
    when(store.dependencies("team", "upstream")).thenReturn(List.of(rule));
    var upstream = mock(TaskDto.class);
    when(upstream.id()).thenReturn("upstream");
    when(upstream.teamId()).thenReturn("team");
    when(upstream.status()).thenReturn("COMPLETED");
    when(upstream.version()).thenReturn(12);
    when(facade.findTaskById("upstream")).thenReturn(Optional.of(upstream));
    listener.changed(event);
    verify(store).closeTasks("upstream", "已完成");
    verify(store)
        .reserve(rule, "event:upstream@12", "依赖触发", "upstream@12", "系统", event.occurredAt(), "");
    listener.changed(
        TaskStatusChangedEvent.of(
            "other", "other", "team", "thread", "IN_PROGRESS", "CANCELLED", null, "owner"));
    verify(store).closeTasks("other", "已取消");
    verify(store, never()).dependencies("team", "other");
  }

  @Test
  void aQueuedReceiptFromAnOlderVersionCannotRestartAfterCancellationOrPause() {
    var active = rule("已启用", spec("事件", "工单升级"));
    when(store.lock("rule"))
        .thenReturn(
            new Rule(
                active.id(),
                active.project(),
                active.owner(),
                active.clientKey(),
                active.spec(),
                "已暂停",
                3,
                null));
    var run = pending(0);
    service.tick(Instant.now());
    verify(store).finish(eq(run), eq("已取消"), anyString(), isNull(), eq(0), isNull());
    verify(tasks, never()).dispatch(any(), any(), any());
  }

  @Test
  void transientFailuresRetryTheSameReceiptOnlyWithinBudget() {
    rule("已启用", spec("事件", "工单升级"));
    when(tasks.dispatch(any(), any(), any())).thenThrow(new IllegalStateException("transient"));
    Run first = pending(0);
    service.tick(Instant.now());
    verify(store).finish(eq(first), eq("失败"), anyString(), isNull(), eq(1), any(Instant.class));
    Run second = pending(1);
    service.tick(Instant.now());
    verify(store).finish(eq(second), eq("失败"), anyString(), isNull(), eq(2), isNull());
  }
}
