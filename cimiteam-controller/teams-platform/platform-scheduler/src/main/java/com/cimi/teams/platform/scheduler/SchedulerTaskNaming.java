package com.cimi.teams.platform.scheduler;

/**
 * 一期持久化定时任务（db-scheduler）与单活调度任务名称常量。
 *
 * <p>统一维护任务标识，避免业务模块散落魔法字符串，确保 {@code scheduled_tasks} 与 {@code shedlock} 表中的任务名全局一致。
 */
public final class SchedulerTaskNaming {

  /** Mailbox 唤醒补偿扫描任务。 */
  public static final String MAILBOX_WAKE_SCAN = "mailbox-wake-scan";

  /** Mailbox 租约超时与 Worker 存活对账任务。 */
  public static final String LEASE_RECONCILE = "lease-reconcile";

  /** Outbox 事件表补偿中继至 Kafka 任务。 */
  public static final String OUTBOX_RELAY = "outbox-relay";

  /** 待办逾期状态扫描与提醒任务。 */
  public static final String TODO_OVERDUE_SCAN = "todo-overdue-scan";

  private SchedulerTaskNaming() {
    throw new UnsupportedOperationException("Constants class cannot be instantiated");
  }
}
