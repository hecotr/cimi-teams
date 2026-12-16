package com.cimi.teams.integration.application;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.integration.domain.PackWebhookDeliveryPolicy;
import com.cimi.teams.integration.domain.PackWebhookSigner;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

/** Claim one event at a time so no database lock spans the HTTP request. */
@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
@ConditionalOnProperty(name = "teams.pack.webhook.enabled", havingValue = "true")
public class PackWebhookDispatcher implements SmartLifecycle {
  private final JdbcTemplate db;
  private final PackWebhookClient client;
  private final String project;
  private final String url;
  private final String secret;
  private final int maxAttempts;
  private final long baseMs;
  private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
  private volatile boolean running;

  public PackWebhookDispatcher(
      JdbcTemplate db,
      PackWebhookClient client,
      @Value("${teams.pack.webhook.project}") String project,
      @Value("${teams.pack.webhook.url}") String url,
      @Value("${teams.pack.webhook.secret}") String secret,
      @Value("${teams.pack.webhook.max-attempts:5}") int maxAttempts,
      @Value("${teams.pack.webhook.backoff-base-ms:1000}") long baseMs) {
    URI target = URI.create(url);
    if (project.isBlank()
        || secret.isBlank()
        || target.getHost() == null
        || target.getUserInfo() != null
        || target.getFragment() != null
        || !("https".equalsIgnoreCase(target.getScheme())
            || ("http".equalsIgnoreCase(target.getScheme())
                && "127.0.0.1".equals(target.getHost()))))
      throw new IllegalArgumentException("Invalid Pack webhook configuration");
    this.db = db;
    this.client = client;
    this.project = project;
    this.url = url;
    this.secret = secret;
    this.maxAttempts = PackWebhookDeliveryPolicy.normalizeMaxAttempts(maxAttempts);
    this.baseMs = PackWebhookDeliveryPolicy.normalizeBackoffBaseMs(baseMs);
  }

  @Override
  public void start() {
    scheduler.setThreadNamePrefix("pack-webhook-");
    scheduler.initialize();
    running = true;
    scheduler.scheduleWithFixedDelay(this::scan, Duration.ofSeconds(1));
  }

  @Override
  public void stop() {
    running = false;
    scheduler.shutdown();
  }

  @Override
  public boolean isRunning() {
    return running;
  }

  private record Claim(String id, int attempt, String payload) {}

  public void scan() {
    for (int i = 0; i < PackWebhookDeliveryPolicy.DEFAULT_BATCH_SIZE; i++) {
      if (Thread.currentThread().isInterrupted()) return;
      UUID token = UUID.randomUUID();
      var rows =
          db.query(
              """
 with candidate as (
 select e.id,d.pack_project,d.delegation_id,d.business_task
 from int_pack_event e join int_pack_delegation d on d.id=e.link_id
 where d.pack_project=? and d.is_delete=0 and e.is_delete=0
 and not e.delivered and not e.dead_lettered
 and (e.next_retry_at is null or e.next_retry_at<=now())
 and not exists(select 1 from int_pack_event prior where prior.link_id=e.link_id
 and prior.seq<e.seq and prior.is_delete=0 and not prior.delivered and not prior.dead_lettered)
 order by e.create_time,e.seq limit 1 for update of e skip locked
 )
 update int_pack_event e set claim_token=?,next_retry_at=now()+interval '1 minute',
 update_time=now(),update_by='system' from candidate c where e.id=c.id
 returning e.id,e.attempts+1,json_build_object('eventId',e.id,'packProject',c.pack_project,
 'delegationId',c.delegation_id,'businessTaskId',c.business_task,'linkId',e.link_id,
 'sequence',e.seq,'kind',e.kind,'refId',e.ref_id)::text
 """,
              (rs, n) -> new Claim(rs.getString(1), rs.getInt(2), rs.getString(3)),
              project,
              token);
      if (rows.isEmpty()) return;
      Claim claim = rows.get(0);
      String error = null;
      try {
        String signature =
            PackWebhookSigner.headerValue(secret, claim.payload().getBytes(StandardCharsets.UTF_8));
        client.deliver(url, signature, claim.payload());
      } catch (RuntimeException failure) {
        // Response bodies and exception messages may contain sensitive data.
        error = failure.getClass().getSimpleName();
      }
      boolean dead = error != null && claim.attempt() >= maxAttempts;
      boolean retry = error != null && !dead;
      db.update(
          """
 update int_pack_event set attempts=?, delivered=?, dead_lettered=?, last_error=?,
 next_retry_at=case when ? then now()+? * interval '1 millisecond' end,
 claim_token=null,update_time=now(),update_by='system' where id=? and claim_token=?
 """,
          claim.attempt(),
          error == null,
          dead,
          error,
          retry,
          PackWebhookDeliveryPolicy.nextRetryDelayMs(claim.attempt(), baseMs),
          claim.id(),
          token);
    }
  }
}
