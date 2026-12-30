package com.cimi.teams.mailbox.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.mailbox.api.EnqueueMailboxItemCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.List;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class VerificationDispatch {
  private final WorkspaceFacade workspace;
  private final ApprovalFacade approvals;
  private final TaskFacade tasks;
  private final OrgFacade org;
  private final SessionFacade sessions;
  private final JdbcTemplate db;

  VerificationDispatch(
      WorkspaceFacade workspace,
      ApprovalFacade approvals,
      TaskFacade tasks,
      OrgFacade org,
      SessionFacade sessions,
      JdbcTemplate db) {
    this.workspace = workspace;
    this.approvals = approvals;
    this.tasks = tasks;
    this.org = org;
    this.sessions = sessions;
    this.db = db;
  }

  // 锁一直持有到调用方完成入队和 Outbox 写入。
  @Transactional(propagation = Propagation.MANDATORY)
  public List<EnqueueMailboxItemCommand> prepare(
      String team,
      String verification,
      String conversation,
      List<String> members,
      String message,
      int depth) {
    // 路由与订阅统一先取得会话，再锁验证记录，避免并发重放时锁顺序反转。
    var session = sessions.forMessage(team, conversation, null);
    lock(verification);
    var record = approvals.findPendingVerification(team, verification).orElse(null);
    if (record == null) return List.of();
    var task = tasks.findTaskById(record.taskId()).orElse(null);
    if (task == null
        || !team.equals(task.teamId())
        || conversation == null
        || !conversation.equals(task.conversationId())
        || task.archived()
        || record.artifactVersionIds().stream()
            .anyMatch(id -> !workspace.belongsToRoot(id, task.rootId()))
        || task.paused()
        || Set.of("COMPLETED", "CANCELLED", "BLOCKED", "PAUSED", "FAILED", "ARCHIVED")
            .contains(task.status())) return List.of();
    var targets = members.stream().distinct().sorted().toList();
    if (targets.isEmpty()
        || targets.stream()
            .anyMatch(
                m ->
                    org.findMemberById(team, m)
                        .filter(a -> "AGENT".equals(a.memberType()) && "ACTIVE".equals(a.status()))
                        .isEmpty())) return List.of();
    if (!task.rootId().equals(session.rootTaskId())) return List.of();
    String source = message == null ? "SUBSCRIPTION" : "MENTION";
    String sourceId = message == null ? verification : message;
    return targets.stream()
        .map(
            member -> {
              var target = sessions.ensureMemberSession(session.id(), member);
              db.update(
                  """
        insert into mb_verification_source(id,verification_id,member_id,source_type,source_id,create_by,update_by)
        values (?,?,?,?,?,'SYSTEM','SYSTEM') on conflict do nothing
        """,
                  IdGenerator.nextId(),
                  verification,
                  member,
                  source,
                  sourceId);
              return new EnqueueMailboxItemCommand(
                  target.id(),
                  member,
                  session.id(),
                  team,
                  "VERIFICATION_REQUESTED",
                  "VERIFICATION",
                  verification,
                  task.id(),
                  3,
                  "VERIFY:" + verification + ":" + member,
                  false,
                  sourceId,
                  depth,
                  null);
            })
        .toList();
  }

  private void lock(String verification) {
    db.queryForObject(
        "select 1 from pg_advisory_xact_lock(hashtextextended(?,0))",
        Integer.class,
        "VERIFY:" + verification);
  }

  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onDecision(TodoDecidedEvent event) {
    if (!"ACCEPTANCE_RECORD".equals(event.targetType()) || event.targetId() == null) return;
    lock(event.targetId());
    db.update(
        """
      update mb_mailbox_item set status='CANCELLED',result_note='VERIFICATION_DECIDED',
       update_time=now(),update_by=?,version=version+1
      where trigger_ref_type='VERIFICATION' and trigger_ref_id=? and status='READY' and is_delete=0
      """,
        event.decidedBy(),
        event.targetId());
  }
}
