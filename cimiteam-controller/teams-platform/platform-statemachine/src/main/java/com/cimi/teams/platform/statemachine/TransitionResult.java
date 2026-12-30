package com.cimi.teams.platform.statemachine;

import java.time.Instant;
import java.util.Objects;

/**
 * 状态机转换执行结果。
 *
 * @param fromState 转换前状态
 * @param toState 转换后目标状态
 * @param command 触发转换的命令
 * @param occurredAt 转换完成的 UTC 时间戳
 * @param <S> 状态枚举类型
 * @param <C> 命令枚举类型
 */
public record TransitionResult<S extends Enum<S>, C extends Enum<C>>(
    S fromState, S toState, C command, Instant occurredAt) {

  /** 紧凑构造器：校验关键字段非空。 */
  public TransitionResult {
    Objects.requireNonNull(fromState, "fromState must not be null");
    Objects.requireNonNull(toState, "toState must not be null");
    Objects.requireNonNull(command, "command must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }
}
