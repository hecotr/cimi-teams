package com.cimi.teams.bootstrap;

import com.cimi.teams.platform.messaging.outbox.OutboxRelay;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
@ConditionalOnProperty(name = "teams.outbox.enabled", havingValue = "true")
public class OutboxRelayJob {
  private final OutboxRelay relay;

  public OutboxRelayJob(OutboxRelay relay) {
    this.relay = relay;
  }

  @Scheduled(fixedDelayString = "${teams.outbox.interval-ms:300}")
  @SchedulerLock(name = "outbox-relay", lockAtMostFor = "PT1M")
  public void publish() {
    relay.relayBatch();
  }
}
