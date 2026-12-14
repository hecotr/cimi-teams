package com.cimi.teams.admin.application;

import com.cimi.teams.agent.api.PermissionDecided;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.im.api.MessageRecalledEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Synchronous listeners keep audit records and the originating mutation in one transaction. */
@Component
public class GovernanceAudit {
  private final AuditFacade audit;
  private final JdbcTemplate db;

  public GovernanceAudit(AuditFacade audit, JdbcTemplate db) {
    this.audit = audit;
    this.db = db;
  }

  @EventListener
  public void recalled(MessageRecalledEvent e) {
    var team =
        db.queryForObject(
            "select team_id from im_conversation where id=?", String.class, e.conversationId());
    audit.record(
        new RecordAuditCommand(
            e.recalledBy(),
            "USER",
            null,
            "message.recall",
            "MESSAGE",
            e.messageId(),
            team,
            "conversation=" + e.conversationId(),
            null,
            "WEB",
            null,
            "SUCCESS"));
  }

  @EventListener
  public void decided(TodoDecidedEvent e) {
    audit.record(
        new RecordAuditCommand(
            e.decidedBy(),
            "USER",
            null,
            "todo.decide",
            "TODO",
            e.todoId(),
            e.teamId(),
            e.kind() + " " + e.decision() + " via " + e.decidedVia(),
            null,
            "WEB",
            null,
            "SUCCESS"));
  }

  @EventListener
  public void permission(PermissionDecided e) {
    var team =
        db.queryForObject(
            "select (select team_id from mb_activation where id=?)",
            String.class,
            e.activationId());
    boolean system = e.decidedBy() == null;
    audit.record(
        new RecordAuditCommand(
            system ? "system" : e.decidedBy(),
            system ? "SYSTEM" : "USER",
            null,
            "permission.decide",
            "PERMISSION",
            e.id(),
            team,
            e.source() + " " + e.decision() + " activation=" + e.activationId(),
            null,
            system ? "GRPC" : "WEB",
            null,
            e.decision().startsWith("REJECT") ? "DENIED" : "SUCCESS"));
  }
}
