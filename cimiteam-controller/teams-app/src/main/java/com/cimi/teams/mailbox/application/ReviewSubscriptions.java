package com.cimi.teams.mailbox.application;

import com.cimi.teams.approval.api.VerificationRequested;
import com.cimi.teams.mailbox.api.EnqueueMailboxItemCommand;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.task.api.TaskWorkflow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewSubscriptions {
  private final VerificationDispatch dispatch;
  private final TaskWorkflow workflow;
  private final JdbcTemplate db;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final SessionFacade sessions;
  private final MailboxFacade mailbox;

  public ReviewSubscriptions(
      VerificationDispatch dispatch,
      TaskWorkflow workflow,
      JdbcTemplate db,
      OrgFacade org,
      TaskFacade tasks,
      SessionFacade sessions,
      MailboxFacade mailbox) {
    this.dispatch = dispatch;
    this.workflow = workflow;
    this.db = db;
    this.org = org;
    this.tasks = tasks;
    this.sessions = sessions;
    this.mailbox = mailbox;
  }

  private TaskDto ownedTask(String id, String actor) {
    var task =
        tasks
            .findTaskById(id)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "任务不存在"));
    if (org.findTeamById(task.teamId()).filter(t -> actor.equals(t.ownerUserId())).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4030, "需要团队所有者权限");
    return task;
  }

  private boolean activeAgent(String team, String member) {
    return org.findMemberById(team, member)
        .filter(m -> "AGENT".equals(m.memberType()) && "ACTIVE".equals(m.status()))
        .isPresent();
  }

  public void subscribe(String id, String member, Instant expires, String actor) {
    var task = ownedTask(id, actor);
    if (expires == null || !expires.isAfter(Instant.now()) || !activeAgent(task.teamId(), member))
      throw new BizException(CommonErrorCode.COMMON_4000, "请选择有效的 Agent 和未来的到期时间");
    db.update(
"""
insert into mb_review_subscription(id,task_id,member_id,expires_at,create_by,update_by)
values(?,?,?,?,?,?)
on conflict(task_id,member_id) do update set expires_at=excluded.expires_at,
is_delete=0,enabled=true,update_by=excluded.update_by,update_time=now()
""",
        IdGenerator.nextId(),
        id,
        member,
        Timestamp.from(expires),
        actor,
        actor);
  }

  public void cancel(String id, String member, String actor) {
    ownedTask(id, actor);
    db.update(
        "update mb_review_subscription set is_delete=1,update_by=?,update_time=now() where task_id=? and member_id=? and is_delete=0",
        actor,
        id,
        member);
  }

  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onReview(TaskStatusChangedEvent event) {
    if (!"IN_REVIEW".equals(event.toStatus())) return;
    var members = reviewers(event.taskId());
    if (members.isEmpty()) return;
    var task = tasks.findTaskById(event.taskId()).orElseThrow();
    if (!"IN_REVIEW".equals(task.status()) || !task.teamId().equals(event.teamId())) return;
    for (String member : members) {
      if (!activeAgent(task.teamId(), member)) continue;
      var session =
          sessions.ensureTeamSession(task.teamId(), "TASK", task.conversationId(), task.rootId());
      var target = sessions.ensureMemberSession(session.id(), member);
      String key = "REVIEW:" + task.id() + ":" + task.currentRound() + ":" + member;
      mailbox.enqueueItems(
          List.of(
              new EnqueueMailboxItemCommand(
                  target.id(),
                  member,
                  session.id(),
                  task.teamId(),
                  "REVIEW_REQUESTED",
                  "TASK",
                  task.id(),
                  task.id(),
                  3,
                  key,
                  false,
                  event.eventId(),
                  0,
                  null)));
    }
  }

  public record Subscription(String memberId, Instant expiresAt, boolean enabled) {}

  public List<Subscription> list(String id, String actor) {
    ownedTask(id, actor);
    return db.query(
        "select member_id,expires_at,enabled from mb_review_subscription where task_id=? and is_delete=0 and expires_at>clock_timestamp() order by member_id",
        (rs, n) ->
            new Subscription(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getBoolean(3)),
        id);
  }

  public void setEnabled(String id, String member, boolean enabled, String actor) {
    ownedTask(id, actor);
    if (db.update(
            "update mb_review_subscription set enabled=?,update_by=?,update_time=now() where task_id=? and member_id=? and is_delete=0 and expires_at>clock_timestamp()",
            enabled,
            actor,
            id,
            member)
        != 1) throw new BizException(CommonErrorCode.COMMON_4040, "订阅已过期或不存在");
  }

  @Transactional(rollbackFor = Exception.class)
  public void wake(String id, String member, String request, String actor) {
    var task = ownedTask(id, actor);
    org.requireActiveTeam(task.teamId());
    if (request == null
        || request.isBlank()
        || request.length() > 96
        || !activeAgent(task.teamId(), member))
      throw new BizException(CommonErrorCode.COMMON_4000, "请求标识或成员无效");
    if (task.paused()
        || task.archived()
        || java.util.Set.of("COMPLETED", "CANCELLED", "BLOCKED").contains(task.status()))
      throw new BizException(CommonErrorCode.COMMON_4090, "任务不可唤醒");
    String key = "MANUAL:" + id + ":" + member + ":" + request;
    db.queryForObject(
        "select 1 from pg_advisory_xact_lock(hashtextextended(?,0))", Integer.class, key);
    var session =
        sessions.ensureTeamSession(task.teamId(), "TASK", task.conversationId(), task.rootId());
    var target = sessions.ensureMemberSession(session.id(), member);
    mailbox.enqueueItems(
        List.of(
            new EnqueueMailboxItemCommand(
                target.id(),
                member,
                session.id(),
                task.teamId(),
                "MANUAL_WAKE",
                "TASK",
                id,
                id,
                1,
                key,
                false,
                null,
                0,
                null)));
  }

  private List<String> reviewers(String taskId) {
    var members = new java.util.LinkedHashSet<>(workflow.reviewers(taskId));
    members.addAll(
        db.queryForList(
"""
select member_id from mb_review_subscription where task_id=? and is_delete=0 and enabled and expires_at>clock_timestamp()
order by member_id for update
""",
            String.class,
            taskId));
    return List.copyOf(members);
  }

  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onVerification(VerificationRequested event) {
    var task = tasks.findTaskById(event.taskId()).orElse(null);
    if (task == null || !task.teamId().equals(event.teamId())) return;
    var members = reviewers(task.id()).stream().filter(m -> activeAgent(task.teamId(), m)).toList();
    if (!members.isEmpty())
      mailbox.enqueueItems(
          dispatch.prepare(
              task.teamId(), event.verificationId(), task.conversationId(), members, null, 0));
  }
}
