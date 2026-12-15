package com.cimi.teams.mailbox.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.mailbox.api.EnqueueMailboxItemCommand;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.infrastructure.ActivationEntity;
import com.cimi.teams.mailbox.infrastructure.ActivationMapper;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import java.util.List;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** AG-043：由原成员会话在独立的下一轮领取纠偏指令。 */
@Service
public class ActivationSteering {
  private static final Set<String> TERMINAL = Set.of("COMPLETED", "ARCHIVED", "CANCELLED");
  private final JdbcTemplate db;
  private final ActivationMapper activations;
  private final MailboxFacade mailbox;
  private final OrgFacade org;
  private final SessionFacade sessions;
  private final ImFacade im;
  private final TaskFacade tasks;
  private final AuditFacade audit;

  public ActivationSteering(
      JdbcTemplate db,
      ActivationMapper activations,
      MailboxFacade mailbox,
      OrgFacade org,
      SessionFacade sessions,
      ImFacade im,
      TaskFacade tasks,
      AuditFacade audit) {
    this.db = db;
    this.activations = activations;
    this.mailbox = mailbox;
    this.org = org;
    this.sessions = sessions;
    this.im = im;
    this.tasks = tasks;
    this.audit = audit;
  }

  public record Request(String requestId, String instruction) {}

  public record Result(String id, String status, String deliveryActivationId) {}

  private record Saved(Result result, String text) {}

  @Transactional
  public Result queue(String id, String actor, Request request) {
    if (request == null
        || request.requestId() == null
        || !request.requestId().matches("[a-zA-Z0-9_.-]{1,64}")
        || request.instruction() == null
        || request.instruction().isBlank()
        || request.instruction().length() > 2000
        || request.instruction().indexOf(0) >= 0)
      throw new BizException(CommonErrorCode.COMMON_4000, "请提供有效的请求标识和 1 至 2000 字的纠偏指令");
    var a = activations.lockForSteering(id);
    if (a == null) throw new BizException(CommonErrorCode.COMMON_4040);
    authorize(a, actor);
    String text = request.instruction().strip();
    var prior =
        db
            .query(
                """
       select s.id,s.instruction,i.status,i.activation_id from mb_steer s
       join mb_mailbox_item i on i.trigger_ref_id=s.id and i.trigger_type='STEER' and i.is_delete=0
       where s.activation_id=? and s.create_by=? and s.request_id=? and s.is_delete=0
       """,
                (r, i) ->
                    new Saved(
                        new Result(
                            r.getString(1),
                            "READY".equals(r.getString(3)) ? "QUEUED" : r.getString(3),
                            r.getString(4)),
                        r.getString(2)),
                id,
                actor,
                request.requestId())
            .stream()
            .findFirst();
    if (prior.isPresent()) {
      if (!prior.get().text().equals(text))
        throw new BizException(CommonErrorCode.COMMON_4090, "相同请求标识不能更改指令");
      return prior.get().result();
    }
    if (!List.of("CLAIMED", "SUBMITTED", "RUNNING").contains(a.getStatus())
        || !Boolean.TRUE.equals(
            db.queryForObject(
                """
         select exists(select 1 from mb_lease where activation_id=? and fencing_token=? and is_delete=0
          and holder_worker_id is not null and expires_at > (clock_timestamp() at time zone 'Asia/Shanghai'))
         """,
                Boolean.class,
                id,
                a.getFencingToken())))
      throw new BizException(CommonErrorCode.COMMON_4090, "目标执行已结束或租约失效");
    if (a.getTaskId() != null
        && tasks
            .findTaskById(a.getTaskId())
            .filter(
                t ->
                    !t.archived()
                        && !t.paused()
                        && !TERMINAL.contains(t.status())
                        && a.getTeamId().equals(t.teamId()))
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4090, "任务已不可执行");
    String ref = IdGenerator.nextId();
    db.update(
        "insert into mb_steer(id,activation_id,request_id,instruction,create_by,update_by) values(?,?,?,?,?,?)",
        ref,
        id,
        request.requestId(),
        text,
        actor,
        actor);
    mailbox.enqueueItems(
        List.of(
            new EnqueueMailboxItemCommand(
                a.getMemberSessionId(),
                a.getTeamMemberId(),
                a.getTeamSessionId(),
                a.getTeamId(),
                "STEER",
                "STEER",
                ref,
                a.getTaskId(),
                0,
                "STEER:" + ref,
                false,
                id,
                0,
                null)));
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "activation.steer",
            "ACTIVATION",
            id,
            a.getTeamId(),
            "queued=" + ref,
            null,
            "WEB",
            null,
            "SUCCESS"));
    return new Result(ref, "QUEUED", null);
  }

  private void authorize(ActivationEntity a, String actor) {
    var session =
        sessions
            .findTeamSessionById(a.getTeamSessionId())
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
    if (actor == null
        || !actor.equals(org.requireActiveTeam(a.getTeamId()).ownerUserId())
        || !a.getTeamId().equals(session.teamId())
        || session.conversationId() == null
        || im.visibleConversation(session.conversationId(), actor)
            .filter(c -> a.getTeamId().equals(c.teamId()))
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4030, "仅会话内的团队负责人可纠偏");
    if (!"ACTIVE".equals(session.status())
        || sessions
            .findMemberSessionById(a.getMemberSessionId())
            .filter(
                m ->
                    "ACTIVE".equals(m.status())
                        && m.teamSessionId().equals(session.id())
                        && m.teamMemberId().equals(a.getTeamMemberId()))
            .isEmpty()
        || org.findMemberById(a.getTeamId(), a.getTeamMemberId())
            .filter(m -> "ACTIVE".equals(m.status()) && "AGENT".equals(m.memberType()))
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4090, "成员或会话不可执行");
  }

  public String instruction(String activation, long token, String item) {
    return db
        .query(
            """
      select s.instruction from mb_mailbox_item i
      join mb_steer s on s.id=i.trigger_ref_id and s.activation_id=i.causation_id and s.is_delete=0
      join mb_lease l on l.member_session_id=i.member_session_id and l.activation_id=i.activation_id and l.is_delete=0
      where i.id=? and i.activation_id=? and i.trigger_type='STEER' and i.status='CLAIMED' and i.is_delete=0
      and l.fencing_token=? and l.holder_worker_id is not null and l.expires_at>(clock_timestamp() at time zone 'Asia/Shanghai')
      """,
            (r, i) -> r.getString(1),
            item,
            activation,
            token)
        .stream()
        .findFirst()
        .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030));
  }

  @EventListener
  public void stop(TaskStatusChangedEvent event) {
    if (TERMINAL.contains(event.toStatus()))
      db.update(
          "update mb_mailbox_item set status='CANCELLED',result_note='TASK_ENDED',version=version+1,update_time=now() where task_id=? and trigger_type='STEER' and status='READY' and is_delete=0",
          event.taskId());
  }
}
