package com.cimi.teams.platform.core.context;

import java.util.Map;
import java.util.Objects;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

/**
 * 异步任务上下文传播装饰器。
 *
 * <p>在任务提交时捕获父线程的 {@link RequestContext} 与 SLF4J {@link MDC} 快照，在工作线程执行前注入， 并在执行完成（含抛出异常）后的 {@code
 * finally} 块中恢复工作线程原有上下文或彻底清理，防止线程池复用造成上下文串号。
 */
public class ContextAwareTaskDecorator implements TaskDecorator {

  @Override
  public Runnable decorate(Runnable runnable) {
    Objects.requireNonNull(runnable, "runnable must not be null");
    RequestContext capturedContext = RequestContextHolder.getOrNull();
    Map<String, String> capturedMdc = MDC.getCopyOfContextMap();

    return () -> {
      RequestContext previousContext = RequestContextHolder.getOrNull();
      Map<String, String> previousMdc = MDC.getCopyOfContextMap();
      try {
        applyMdc(capturedMdc);
        if (capturedContext != null) {
          RequestContextHolder.set(capturedContext);
        } else {
          RequestContextHolder.clear();
        }
        runnable.run();
      } finally {
        if (previousContext != null) {
          RequestContextHolder.set(previousContext);
        } else {
          RequestContextHolder.clear();
        }
        applyMdc(previousMdc);
      }
    };
  }

  private static void applyMdc(Map<String, String> mdcMap) {
    if (mdcMap == null || mdcMap.isEmpty()) {
      MDC.clear();
    } else {
      MDC.setContextMap(mdcMap);
    }
  }
}
