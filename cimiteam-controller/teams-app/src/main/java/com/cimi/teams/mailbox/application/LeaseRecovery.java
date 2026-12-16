package com.cimi.teams.mailbox.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LeaseRecovery {
  private final MailboxApplicationService mailbox;
  private final AuditFacade audit;

  public LeaseRecovery(MailboxApplicationService mailbox, AuditFacade audit) {
    this.mailbox = mailbox;
    this.audit = audit;
  }

  @Transactional
  public int run(String actor) {
    int count = mailbox.recoverExpired();
    if (actor != null || count > 0)
      audit.record(
          new RecordAuditCommand(
              actor == null ? "SYSTEM" : actor,
              actor == null ? "SYSTEM" : "USER",
              null,
              "ops.reconcile",
              "ACTIVATION",
              null,
              null,
              "回收过期执行 " + count,
              null,
              actor == null ? "SYSTEM" : "WEB",
              null,
              "SUCCESS"));
    return count;
  }
}
