package com.cimi.teams.platform.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** {@link SchedulerTaskNaming} 常量约定测试。 */
class SchedulerTaskNamingTest {

  @Test
  void shouldExposeExpectedPhase1TaskNames() {
    assertThat(SchedulerTaskNaming.MAILBOX_WAKE_SCAN).isEqualTo("mailbox-wake-scan");
    assertThat(SchedulerTaskNaming.LEASE_RECONCILE).isEqualTo("lease-reconcile");
    assertThat(SchedulerTaskNaming.OUTBOX_RELAY).isEqualTo("outbox-relay");
    assertThat(SchedulerTaskNaming.TODO_OVERDUE_SCAN).isEqualTo("todo-overdue-scan");

    Set<String> uniqueNames =
        Set.of(
            SchedulerTaskNaming.MAILBOX_WAKE_SCAN,
            SchedulerTaskNaming.LEASE_RECONCILE,
            SchedulerTaskNaming.OUTBOX_RELAY,
            SchedulerTaskNaming.TODO_OVERDUE_SCAN);
    assertThat(uniqueNames).hasSize(4);
  }
}
