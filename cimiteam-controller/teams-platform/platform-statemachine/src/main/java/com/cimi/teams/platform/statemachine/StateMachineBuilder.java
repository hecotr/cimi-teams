package com.cimi.teams.platform.statemachine;

import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.ErrorCode;
import com.cimi.teams.platform.statemachine.StateMachine.TransitionRule;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * {@link StateMachine} 流式构建器。
 *
 * <p>支持声明式注册 {@code from(S) -> on(C) -> to(S)} 规则以及可选的 {@code guard} 和 {@code action}。 若同一 {@code
 * (fromState, command)} 被重复注册，将在构建期立即抛出 {@link IllegalStateException}。
 *
 * @param <S> 状态枚举类型
 * @param <C> 命令枚举类型
 * @param <CTX> 转换上下文类型
 */
public final class StateMachineBuilder<S extends Enum<S>, C extends Enum<C>, CTX> {

  private final Map<S, Map<C, TransitionRule<S, C, CTX>>> transitionTable = new LinkedHashMap<>();
  private ErrorCode invalidTransitionErrorCode = CommonErrorCode.COMMON_4221;

  StateMachineBuilder() {}

  /**
   * 自定义非法状态转换或守卫不通过时抛出的错误码（默认 {@link CommonErrorCode#COMMON_4221}）。
   *
   * @param errorCode 错误码，不能为空
   * @return 当前构建器
   */
  public StateMachineBuilder<S, C, CTX> invalidTransitionErrorCode(ErrorCode errorCode) {
    this.invalidTransitionErrorCode =
        Objects.requireNonNull(errorCode, "errorCode must not be null");
    return this;
  }

  /**
   * 开始声明一条状态转换规则。
   *
   * @return 单条规则构建器
   */
  public TransitionBuilder<S, C, CTX> transition() {
    return new TransitionBuilder<>(this);
  }

  /**
   * 直接注册一条无守卫、无动作的转换规则。
   *
   * @param from 起始状态
   * @param command 触发命令
   * @param to 目标状态
   * @return 当前构建器
   */
  public StateMachineBuilder<S, C, CTX> addTransition(S from, C command, S to) {
    return addTransition(from, command, to, null, null);
  }

  /**
   * 直接注册一条完整转换规则。
   *
   * @param from 起始状态，不能为空
   * @param command 触发命令，不能为空
   * @param to 目标状态，不能为空
   * @param guard 可选前置守卫
   * @param action 可选后置动作
   * @return 当前构建器
   */
  public StateMachineBuilder<S, C, CTX> addTransition(
      S from, C command, S to, Predicate<CTX> guard, Consumer<CTX> action) {
    Objects.requireNonNull(from, "from state must not be null");
    Objects.requireNonNull(command, "command must not be null");
    Objects.requireNonNull(to, "to state must not be null");

    Map<C, TransitionRule<S, C, CTX>> byCommand =
        transitionTable.computeIfAbsent(from, ignored -> new LinkedHashMap<>());
    if (byCommand.containsKey(command)) {
      throw new IllegalStateException(
          String.format("重复注册状态转换规则: from=%s, command=%s", from.name(), command.name()));
    }
    byCommand.put(command, new TransitionRule<>(from, command, to, guard, action));
    return this;
  }

  /**
   * 构建不可变且线程安全的 {@link StateMachine} 实例。
   *
   * @return 新的状态机实例
   */
  public StateMachine<S, C, CTX> build() {
    return new StateMachine<>(transitionTable, invalidTransitionErrorCode);
  }

  /**
   * 单条转换规则流式构建器。
   *
   * @param <S> 状态枚举类型
   * @param <C> 命令枚举类型
   * @param <CTX> 转换上下文类型
   */
  public static final class TransitionBuilder<S extends Enum<S>, C extends Enum<C>, CTX> {

    private final StateMachineBuilder<S, C, CTX> parent;
    private S fromState;
    private C command;
    private S toState;
    private Predicate<CTX> guard;
    private Consumer<CTX> action;

    private TransitionBuilder(StateMachineBuilder<S, C, CTX> parent) {
      this.parent = parent;
    }

    /**
     * 指定起始状态。
     *
     * @param fromState 起始状态
     * @return 当前规则构建器
     */
    public TransitionBuilder<S, C, CTX> from(S fromState) {
      this.fromState = fromState;
      return this;
    }

    /**
     * 指定触发命令。
     *
     * @param command 触发命令
     * @return 当前规则构建器
     */
    public TransitionBuilder<S, C, CTX> on(C command) {
      this.command = command;
      return this;
    }

    /**
     * 指定目标状态。
     *
     * @param toState 目标状态
     * @return 当前规则构建器
     */
    public TransitionBuilder<S, C, CTX> to(S toState) {
      this.toState = toState;
      return this;
    }

    /**
     * 指定可选前置守卫条件。
     *
     * @param guard 守卫断言
     * @return 当前规则构建器
     */
    public TransitionBuilder<S, C, CTX> guard(Predicate<CTX> guard) {
      this.guard = guard;
      return this;
    }

    /**
     * 指定可选后置执行动作。
     *
     * @param action 后置动作
     * @return 当前规则构建器
     */
    public TransitionBuilder<S, C, CTX> action(Consumer<CTX> action) {
      this.action = action;
      return this;
    }

    /**
     * 提交当前规则并返回上级 {@link StateMachineBuilder}。
     *
     * @return 上级构建器
     */
    public StateMachineBuilder<S, C, CTX> and() {
      return parent.addTransition(fromState, command, toState, guard, action);
    }
  }
}
