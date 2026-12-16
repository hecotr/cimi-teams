package com.cimi.teams.mailbox.application;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.api.MailboxFacade;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 周期唤醒扫描任务（{@code mailbox-wake-scan}，R16）。
 *
 * <p>仅在 {@link TeamsRole#SCHEDULER} 角色实例启用，通过 ShedLock 保证集群单实例执行：定期扫描所有存在到期 {@code READY}
 * 待办且当前无有效租约的成员会话，补发 {@code mailbox.ready} Outbox 事件（兜底防抖到期、并发回压释放与重试退避到期）。
 */
@Component
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
public class MailboxWakeScanJob {

  private static final Logger log = LoggerFactory.getLogger(MailboxWakeScanJob.class);

  /** 单次扫描最大成员会话数。 */
  private static final int DEFAULT_SCAN_BATCH_SIZE = 200;

  private final MailboxFacade mailboxFacade;

  /**
   * 构造唤醒扫描任务。
   *
   * @param mailboxFacade Mailbox 门面服务
   */
  public MailboxWakeScanJob(MailboxFacade mailboxFacade) {
    this.mailboxFacade = mailboxFacade;
  }

  /** 每 5 秒执行一次 {@code mailbox-wake-scan} 扫描。 */
  @Scheduled(fixedDelayString = "${teams.mailbox.wake-scan-interval-ms:5000}")
  @SchedulerLock(name = "mailbox-wake-scan", lockAtLeastFor = "PT2S", lockAtMostFor = "PT30S")
  public void scanWakeableSessions() {
    int woken = mailboxFacade.scanWakeableSessions(DEFAULT_SCAN_BATCH_SIZE);
    if (woken > 0) {
      log.debug("mailbox-wake-scan 补发唤醒通知完成: wokenSessions={}", woken);
    }
  }
}
