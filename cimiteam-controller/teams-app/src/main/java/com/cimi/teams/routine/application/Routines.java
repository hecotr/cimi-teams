package com.cimi.teams.routine.application;

import static com.cimi.teams.routine.application.RoutineSpec.checkText;
import static com.cimi.teams.routine.application.RoutineSpec.invalid;
import static com.cimi.teams.routine.application.RoutineStore.conflict;

import com.cimi.teams.platform.core.error.BizException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class Routines {
  private static final Logger LOG = LoggerFactory.getLogger(Routines.class);
  private final RoutineStore store;
  private final RoutineTasks tasks;
  private final TransactionTemplate tx;

  public Routines(RoutineStore store, RoutineTasks tasks, PlatformTransactionManager transactions) {
    this.store = store;
    this.tasks = tasks;
    this.tx = new TransactionTemplate(transactions);
  }

  public record Draft(String clientKey, int version, RoutineSpec spec) {}

  public record Change(String status, int version) {}

  public record Trigger(
      int version, String kind, String eventId, String signal, BigDecimal value, String runId) {}

  public record Rule(
      String id,
      String project,
      String owner,
      String clientKey,
      RoutineSpec spec,
      String status,
      int version,
      Instant nextAt) {}

  public record Run(
      String id,
      int ruleVersion,
      String trigger,
      String event,
      String action,
      String actor,
      String status,
      String taskId,
      String reason,
      int attempt,
      Instant dueAt,
      Instant occurredAt) {}

  public record Receipt(String id, boolean duplicate) {}

  public record View(Rule rule, List<Run> runs) {}

  public List<View> list(String project, String owner) {
    tasks.access(project, owner, false);
    return store.rules(project, owner).stream()
        .map(rule -> new View(rule, store.runs(rule.id())))
        .toList();
  }

  private Rule require(String project, String owner, String id, int version) {
    tasks.access(project, owner, true);
    Rule rule = store.lock(id);
    if (!project.equals(rule.project()) || !owner.equals(rule.owner()))
      throw RoutineStore.missing();
    if (version != rule.version()) throw conflict();
    return rule;
  }

  public record Preview(
      String teamId, String agentMemberId, String trigger, String action, Instant nextAt) {}

  // Validate the same candidate and execution identity as save/enable, without reserving a run.
  @org.springframework.transaction.annotation.Transactional(readOnly = true)
  public Preview preview(String project, String owner, RoutineSpec spec) {
    if (spec == null) throw invalid("缺少自动化规则");
    spec.validate();
    var members = tasks.authorize(project, owner, spec);
    Instant next = "定时".equals(spec.trigger()) ? spec.schedule().next(Instant.now()) : null;
    return new Preview(spec.teamId(), members.agent(), spec.trigger(), spec.action(), next);
  }

  public Rule save(String project, String owner, String id, Draft draft) {
    if (draft.spec() == null) throw invalid("缺少自动化规则");
    checkText(draft.clientKey(), 64);
    draft.spec().validate();
    return tx.execute(
        t -> {
          tasks.authorize(project, owner, draft.spec());
          if (id == null) return store.create(project, owner, draft);
          var rule = require(project, owner, id, draft.version());
          if ("已归档".equals(rule.status()) || !rule.clientKey().equals(draft.clientKey()))
            throw conflict();
          return store.change(rule, draft.spec(), "草稿", null);
        });
  }

  public Rule change(String project, String owner, String id, Change change) {
    checkText(change.status(), 16);
    return tx.execute(
        t -> {
          var rule = require(project, owner, id, change.version());
          var status = change.status();
          if (rule.status().equals(status)) return rule;
          if ("已归档".equals(rule.status())
              || !Set.of("已启用", "已暂停", "已归档").contains(status)
              || ("已暂停".equals(status) && !"已启用".equals(rule.status()))) throw conflict();
          Instant next = null;
          if ("已启用".equals(status)) {
            tasks.authorize(project, owner, rule.spec());
            if ("定时".equals(rule.spec().trigger()))
              next = rule.spec().schedule().next(Instant.now());
          }
          return store.change(rule, rule.spec(), status, next);
        });
  }

  public Receipt trigger(String project, String owner, String id, Trigger trigger) {
    checkText(trigger.kind(), 16);
    var receipt =
        tx.execute(
            t -> {
              var rule = require(project, owner, id, trigger.version());
              if ("cancel".equals(trigger.kind())) return cancel(rule, trigger.runId());
              if (!"已启用".equals(rule.status())) throw conflict();
              tasks.authorize(project, owner, rule.spec());
              if ("retry".equals(trigger.kind())) return retry(rule, trigger.runId());
              checkText(trigger.eventId(), 192);
              String key = trigger.eventId().strip();
              if ("manual".equals(trigger.kind()))
                return store.reserve(rule, "manual:" + key, "手动运行", "", owner, Instant.now(), "");
              var spec = rule.spec();
              if (!"event".equals(trigger.kind()) || Set.of("定时", "手动").contains(spec.trigger()))
                throw invalid("此规则不接受事件");
              if ("依赖".equals(spec.trigger())) {
                if (!tasks.dependency(rule).equals(key)) throw invalid("上游版本不匹配");
              } else if (!spec.matches(trigger.signal(), trigger.value()))
                throw invalid("事件与当前触发条件不匹配");
              return store.reserve(
                  rule, "event:" + key, spec.trigger() + "触发", key, owner, Instant.now(), "");
            });
    if (!receipt.duplicate() && !"cancel".equals(trigger.kind())) execute(id, receipt.id());
    return receipt;
  }

  private Receipt cancel(Rule rule, String id) {
    Run run = store.run(rule.id(), id);
    if ("已取消".equals(run.status())) return new Receipt(id, true);
    if (run.dueAt() == null && !("执行中".equals(run.status()) && "创建独立任务".equals(run.action())))
      throw conflict();
    tasks.cancel(rule, run);
    store.finish(run, "已取消", "创建者取消本次运行。", run.taskId(), run.attempt(), null);
    return new Receipt(id, false);
  }

  private Receipt retry(Rule rule, String id) {
    Run run = store.run(rule.id(), id);
    if (run.ruleVersion() != rule.version()
        || !"失败".equals(run.status())
        || run.dueAt() != null
        || run.taskId() != null) throw conflict();
    store.finish(run, "排队中", "创建者手动重试。", null, run.attempt(), Instant.now());
    return new Receipt(id, false);
  }

  /**
   * The window and receipt commit together. A crash before execution leaves a durable pending run.
   */
  void tick(Instant now) {
    for (var id : store.dueRules()) {
      try {
        tx.executeWithoutResult(
            t -> {
              var rule = store.lock(id);
              if (rule.nextAt() == null
                  || rule.nextAt().isAfter(now)
                  || !"已启用".equals(rule.status())) return;
              var window = rule.spec().schedule().due(rule.nextAt(), now, rule.spec().missed());
              String event = window.at().toString();
              store.reserve(
                  rule,
                  "time:" + event,
                  "定时触发",
                  event,
                  "系统",
                  window.skip() ? null : now,
                  window.skip() ? "已错过运行窗口，按照规则跳过。" : "");
              store.advance(rule, window.next());
            });
      } catch (RuntimeException e) {
        LOG.warn("Unable to schedule rule {}", id, e);
      }
    }
    for (var pending : store.pending()) execute(pending.rule(), pending.id());
  }

  private boolean overlap(Rule rule) {
    if (!"创建独立任务".equals(rule.spec().action())) return false;
    boolean active = false;
    for (String id : store.assigned(rule)) {
      String status = tasks.closed(id);
      if (status.isEmpty()) active = true;
      else store.closeTasks(id, status);
    }
    return active;
  }

  /** A task and its receipt are committed in the same database transaction. */
  private void execute(String ruleId, String id) {
    try {
      tx.executeWithoutResult(
          t -> {
            Rule rule = store.lock(ruleId);
            Run run = store.run(ruleId, id);
            if (run.dueAt() == null || run.dueAt().isAfter(Instant.now())) return;
            if (rule.version() != run.ruleVersion() || !"已启用".equals(rule.status())) {
              store.finish(run, "已取消", "授权已变更。", null, run.attempt(), null);
              return;
            }
            var members = tasks.authorize(rule.project(), rule.owner(), rule.spec());
            if ("依赖触发".equals(run.trigger()) && !tasks.dependency(rule).equals(run.event()))
              throw invalid("上游版本已变更");
            if (overlap(rule) && !"允许并行".equals(rule.spec().overlap())) {
              boolean queue = "排队".equals(rule.spec().overlap());
              store.finish(
                  run,
                  queue ? "排队中" : "已跳过",
                  "上一项任务尚未结束。",
                  null,
                  run.attempt(),
                  queue ? Instant.now().plusSeconds(15) : null);
              return;
            }
            String task = tasks.dispatch(rule, run, members);
            String reason =
                switch (run.action()) {
                  case "只提醒我" -> "已生成站内提醒。";
                  case "只记录" -> "仅记录触发。";
                  case "续办已有任务" -> "已将目标写入原任务会话。";
                  default -> "已创建独立任务，等待交付。";
                };
            store.finish(run, task == null ? "已完成" : "执行中", reason, task, run.attempt() + 1, null);
          });
    } catch (RuntimeException failure) {
      if (!(failure instanceof BizException))
        LOG.warn("Unable to dispatch routine run {}", id, failure);
      tx.executeWithoutResult(
          t -> {
            var rule = store.lock(ruleId);
            var run = store.run(ruleId, id);
            if (run.dueAt() == null || run.dueAt().isAfter(Instant.now())) return;
            int attempt = run.attempt() + 1;
            boolean retry = !(failure instanceof BizException) && attempt <= rule.spec().retry();
            String reason =
                failure instanceof BizException ? failure.getMessage() : "任务写入失败，请稍后重试。";
            store.finish(
                run,
                "失败",
                reason,
                null,
                attempt,
                retry
                    ? Instant.now().plusSeconds(Math.max(5, 60L * rule.spec().cooldown()))
                    : null);
          });
    }
  }
}
