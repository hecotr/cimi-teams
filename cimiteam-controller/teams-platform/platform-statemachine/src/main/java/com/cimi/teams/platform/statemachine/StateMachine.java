package com.cimi.teams.platform.statemachine;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.ErrorCode;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 泛型声明式不可变状态机。
 *
 * <p>实例通过 {@link #builder()} 构建，构建完成后内部转换表完全不可变且线程安全，可作为单例在多线程环境下复用。 支持前置守卫（{@code
 * guard}）校验与后置动作（{@code action}）执行；当状态不允许执行指定命令或守卫校验不通过时，统一抛出 {@link BizException}。
 *
 * @param <S> 状态枚举类型
 * @param <C> 命令枚举类型
 * @param <CTX> 转换上下文类型
 */
public final class StateMachine<S extends Enum<S>, C extends Enum<C>, CTX> {

  private static final String DETAIL_CURRENT_STATE = "currentState";
  private static final String DETAIL_COMMAND = "command";
  private static final String DETAIL_ALLOWED_COMMANDS = "allowedCommands";
  private static final String DETAIL_REASON = "reason";
  private static final String REASON_GUARD_REJECTED = "GUARD_REJECTED";

  private final Map<S, Map<C, TransitionRule<S, C, CTX>>> transitionTable;
  private final Map<S, Set<C>> allowedCommandsByState;
  private final ErrorCode invalidTransitionErrorCode;

  StateMachine(
      Map<S, Map<C, TransitionRule<S, C, CTX>>> rawTable, ErrorCode invalidTransitionErrorCode) {
    this.invalidTransitionErrorCode =
        Objects.requireNonNull(
            invalidTransitionErrorCode, "invalidTransitionErrorCode must not be null");
    Map<S, Map<C, TransitionRule<S, C, CTX>>> frozenTable = new LinkedHashMap<>();
    Map<S, Set<C>> frozenAllowed = new LinkedHashMap<>();
    for (Map.Entry<S, Map<C, TransitionRule<S, C, CTX>>> entry : rawTable.entrySet()) {
      Map<C, TransitionRule<S, C, CTX>> commandMap =
          Collections.unmodifiableMap(new LinkedHashMap<>(entry.getValue()));
      frozenTable.put(entry.getKey(), commandMap);
      frozenAllowed.put(
          entry.getKey(), Collections.unmodifiableSet(new LinkedHashSet<>(commandMap.keySet())));
    }
    this.transitionTable = Collections.unmodifiableMap(frozenTable);
    this.allowedCommandsByState = Collections.unmodifiableMap(frozenAllowed);
  }

  /**
   * 创建状态机构建器。
   *
   * @param <S> 状态枚举类型
   * @param <C> 命令枚举类型
   * @param <CTX> 转换上下文类型
   * @return 新的 {@link StateMachineBuilder} 实例
   */
  public static <S extends Enum<S>, C extends Enum<C>, CTX>
      StateMachineBuilder<S, C, CTX> builder() {
    return new StateMachineBuilder<>();
  }

  /**
   * 执行状态转换。
   *
   * <p>若当前状态未注册该命令或守卫条件返回 {@code false}，抛出 {@link BizException} 且不执行后置动作。
   *
   * @param current 当前状态，不能为空
   * @param command 触发命令，不能为空
   * @param context 转换上下文
   * @return 转换结果 {@link TransitionResult}
   * @throws BizException 当状态转换非法或守卫未通过时抛出
   */
  public TransitionResult<S, C> fire(S current, C command, CTX context) {
    Objects.requireNonNull(current, "current state must not be null");
    Objects.requireNonNull(command, "command must not be null");

    TransitionRule<S, C, CTX> rule = findRule(current, command);
    if (rule == null) {
      throw new BizException(
          invalidTransitionErrorCode,
          String.format("当前状态 [%s] 不允许执行命令 [%s]", current.name(), command.name()),
          buildFailureDetails(current, command, null));
    }

    if (rule.guard() != null && !rule.guard().test(context)) {
      throw new BizException(
          invalidTransitionErrorCode,
          String.format("状态 [%s] 执行命令 [%s] 未通过守卫条件校验", current.name(), command.name()),
          buildFailureDetails(current, command, REASON_GUARD_REJECTED));
    }

    if (rule.action() != null) {
      rule.action().accept(context);
    }

    return new TransitionResult<>(current, rule.toState(), command, Instant.now());
  }

  /**
   * 判断在给定上下文下，当前状态是否允许触发指定命令（仅检查规则存在性与守卫，不执行动作）。
   *
   * @param current 当前状态，不能为空
   * @param command 触发命令，不能为空
   * @param context 转换上下文
   * @return 允许转换返回 {@code true}，否则返回 {@code false}
   */
  public boolean canFire(S current, C command, CTX context) {
    Objects.requireNonNull(current, "current state must not be null");
    Objects.requireNonNull(command, "command must not be null");

    TransitionRule<S, C, CTX> rule = findRule(current, command);
    if (rule == null) {
      return false;
    }
    return rule.guard() == null || rule.guard().test(context);
  }

  /**
   * 查询指定状态下已注册的所有允许命令集合（不可变）。
   *
   * @param current 当前状态，不能为空
   * @return 不可变命令集合，终态或无出边状态返回空集合
   */
  public Set<C> allowedCommands(S current) {
    Objects.requireNonNull(current, "current state must not be null");
    return allowedCommandsByState.getOrDefault(current, Collections.emptySet());
  }

  private TransitionRule<S, C, CTX> findRule(S current, C command) {
    Map<C, TransitionRule<S, C, CTX>> byCommand = transitionTable.get(current);
    return byCommand == null ? null : byCommand.get(command);
  }

  private Map<String, Object> buildFailureDetails(S current, C command, String reason) {
    Map<String, Object> details = new LinkedHashMap<>();
    details.put(DETAIL_CURRENT_STATE, current.name());
    details.put(DETAIL_COMMAND, command.name());
    List<String> allowed = allowedCommands(current).stream().map(Enum::name).toList();
    details.put(DETAIL_ALLOWED_COMMANDS, allowed);
    if (reason != null) {
      details.put(DETAIL_REASON, reason);
    }
    return details;
  }

  /** 内部不可变转换规则记录。 */
  record TransitionRule<S extends Enum<S>, C extends Enum<C>, CTX>(
      S fromState, C command, S toState, Predicate<CTX> guard, Consumer<CTX> action) {}
}
