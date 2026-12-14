package com.cimi.teams.mailbox.application;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
public class LeaseRecoveryJob {
  private final LeaseRecovery recovery;

  private final ProgressMonitor monitor;

  public LeaseRecoveryJob(LeaseRecovery recovery, ProgressMonitor monitor) {
    this.monitor = monitor;
    this.recovery = recovery;
  }

  @Scheduled(
      fixedDelayString = "${teams.mailbox.reconcile-ms:30000}",
      initialDelayString = "${teams.mailbox.reconcile-ms:30000}")
  public void scan() {
    recovery.run(null);
  }

  @Scheduled(
      fixedDelayString = "${teams.mailbox.progress-ms:60000}",
      initialDelayString = "${teams.mailbox.progress-ms:60000}")
  public void checkProgress() {
    monitor.scan();
  }
}
