package com.cimi.teams.routine.application;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
class RoutineScheduler {
  private final Routines routines;

  RoutineScheduler(Routines routines) {
    this.routines = routines;
  }

  @Scheduled(fixedDelayString = "${teams.routine.poll-ms:10000}")
  public void run() {
    routines.tick(Instant.now());
  }
}
