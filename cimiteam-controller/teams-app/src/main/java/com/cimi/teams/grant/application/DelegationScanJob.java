package com.cimi.teams.grant.application;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
public class DelegationScanJob {
  private final Delegations delegations;

  public DelegationScanJob(Delegations delegations) {
    this.delegations = delegations;
  }

  @Scheduled(fixedDelayString = "${teams.grant.scan-interval-ms:5000}")
  public void scan() {
    delegations.scan();
  }
}
