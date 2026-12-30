package com.cimi.teams.task.application;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class StageHookRunner implements AutoCloseable {
  private final long timeout;
  private final ThreadPoolExecutor pool =
      new ThreadPoolExecutor(
          0,
          8,
          30,
          TimeUnit.SECONDS,
          new SynchronousQueue<>(),
          r -> {
            Thread thread = new Thread(r, "stage-hook");
            thread.setDaemon(true);
            return thread;
          });

  StageHookRunner(@Value("${teams.stage-hook.timeout-ms:1000}") long timeout) {
    if (timeout <= 0) throw new IllegalArgumentException("stage-hook timeout must be positive");
    this.timeout = timeout;
  }

  boolean run(Callable<Boolean> rule) throws TimeoutException {
    Future<Boolean> job;
    try {
      job = pool.submit(rule);
    } catch (RejectedExecutionException e) {
      throw new BizException(CommonErrorCode.COMMON_4090, "阶段门禁繁忙");
    }
    try {
      return job.get(timeout, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new BizException(CommonErrorCode.COMMON_4090, "阶段门禁中断");
    } catch (ExecutionException e) {
      if (e.getCause() instanceof BizException failure) throw failure;
      throw new BizException(CommonErrorCode.COMMON_4090, "阶段门禁求值失败");
    } finally {
      job.cancel(true);
    }
  }

  @Override
  public void close() {
    pool.shutdownNow();
  }
}
