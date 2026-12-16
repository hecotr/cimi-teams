package com.cimi.teams.platform.core.context;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.MDC;

/**
 * 基于 {@link ThreadLocal} 的请求上下文持有器。
 *
 * <p>在设置与清理上下文时同步维护 SLF4J {@link MDC} 中的 {@code traceId}、{@code userId}、{@code actorId} 字段。推荐优先使用
 * {@link #runWith(RequestContext, Runnable)} 或 {@link #callWith(RequestContext, Supplier)}，确保在
 * {@code finally} 中恢复或清理上下文，避免线程池复用导致串号。
 */
public final class RequestContextHolder {

  /** MDC 键名：链路追踪 ID。 */
  public static final String MDC_TRACE_ID = "traceId";

  /** MDC 键名：用户 ID。 */
  public static final String MDC_USER_ID = "userId";

  /** MDC 键名：执行主体 ID。 */
  public static final String MDC_ACTOR_ID = "actorId";

  private static final ThreadLocal<RequestContext> CONTEXT_HOLDER = new ThreadLocal<>();

  private RequestContextHolder() {
    throw new UnsupportedOperationException("Utility class cannot be instantiated");
  }

  /**
   * 设置当前线程的请求上下文并同步更新 MDC；传入 {@code null} 等价于 {@link #clear()}。
   *
   * @param context 请求上下文
   */
  public static void set(RequestContext context) {
    if (context == null) {
      clear();
      return;
    }
    CONTEXT_HOLDER.set(context);
    syncMdc(MDC_TRACE_ID, context.traceId());
    syncMdc(MDC_USER_ID, context.userId());
    syncMdc(MDC_ACTOR_ID, context.actorId());
  }

  /**
   * 获取当前线程的请求上下文。
   *
   * @return 包含上下文的 {@link Optional}，未设置时返回 {@link Optional#empty()}
   */
  public static Optional<RequestContext> get() {
    return Optional.ofNullable(CONTEXT_HOLDER.get());
  }

  /**
   * 获取当前线程的请求上下文，未设置时返回 {@code null}。
   *
   * @return 当前上下文或 {@code null}
   */
  public static RequestContext getOrNull() {
    return CONTEXT_HOLDER.get();
  }

  /**
   * 获取当前线程必须存在的请求上下文，不存在时抛出 {@link CommonErrorCode#COMMON_4010} 异常。
   *
   * @return 当前请求上下文
   * @throws BizException 当上下文未初始化时抛出
   */
  public static RequestContext require() {
    RequestContext context = CONTEXT_HOLDER.get();
    if (context == null) {
      throw new BizException(CommonErrorCode.COMMON_4010, "请求上下文未初始化");
    }
    return context;
  }

  /** 清理当前线程的请求上下文以及本持有器管理的 MDC 字段。 */
  public static void clear() {
    CONTEXT_HOLDER.remove();
    MDC.remove(MDC_TRACE_ID);
    MDC.remove(MDC_USER_ID);
    MDC.remove(MDC_ACTOR_ID);
  }

  /**
   * 在指定请求上下文作用域内执行无返回值操作，结束后自动恢复先前上下文或清理。
   *
   * @param context 目标请求上下文
   * @param action 待执行动作，不能为空
   */
  public static void runWith(RequestContext context, Runnable action) {
    Objects.requireNonNull(action, "action must not be null");
    RequestContext previous = CONTEXT_HOLDER.get();
    set(context);
    try {
      action.run();
    } finally {
      restore(previous);
    }
  }

  /**
   * 在指定请求上下文作用域内执行有返回值操作，结束后自动恢复先前上下文或清理。
   *
   * @param context 目标请求上下文
   * @param supplier 待执行逻辑，不能为空
   * @param <T> 返回值类型
   * @return 执行结果
   */
  public static <T> T callWith(RequestContext context, Supplier<T> supplier) {
    Objects.requireNonNull(supplier, "supplier must not be null");
    RequestContext previous = CONTEXT_HOLDER.get();
    set(context);
    try {
      return supplier.get();
    } finally {
      restore(previous);
    }
  }

  private static void restore(RequestContext previous) {
    if (previous == null) {
      clear();
    } else {
      set(previous);
    }
  }

  private static void syncMdc(String key, String value) {
    if (value == null || value.isBlank()) {
      MDC.remove(key);
    } else {
      MDC.put(key, value);
    }
  }
}
