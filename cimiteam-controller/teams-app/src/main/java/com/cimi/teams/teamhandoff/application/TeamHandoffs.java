package com.cimi.teams.teamhandoff.application;

import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.teamhandoff.domain.HandoffFlow;
import com.cimi.teams.teamhandoff.domain.HandoffFlow.Action;
import com.cimi.teams.teamhandoff.domain.HandoffFlow.Status;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Offer;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Pending;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Receipt;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Request;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamHandoffs {
  private final HandoffMapper db;
  private final OrgFacade org;
  private final ProjectFacade projects;
  private final TaskFacade tasks;
  private final Clock clock;

  public TeamHandoffs(HandoffMapper db, OrgFacade org, ProjectFacade projects, TaskFacade tasks) {
    this.db = db;
    this.org = org;
    this.projects = projects;
    this.tasks = tasks;
    this.clock = Clock.system(AuditMetaObjectHandler.BEIJING_ZONE);
  }

  public record Publish(
      @NotBlank @Size(max = 64) String callerId,
      @NotBlank @Size(max = 500) String purpose,
      @NotBlank String status,
      @NotNull @Min(0) Integer version) {}

  public record Send(
      @NotBlank @Size(max = 64) String offerId,
      @NotNull @Min(1) Integer offerVersion,
      @NotBlank @Size(max = 64) String clientKey,
      @Size(max = 64) String sourceTaskId,
      @NotBlank @Size(max = 200) String title,
      @NotBlank @Size(max = 4000) String summary,
      @NotBlank @Size(max = 1000) String returnScope,
      LocalDateTime dueAt,
      @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal budget) {}

  public record Respond(
      @NotNull @Min(1) Integer version,
      @NotNull Action action,
      @NotBlank @Size(max = 4000) String note) {}

  // Only the caller's or provider's own task ID can leave the service.
  public record Card(
      String id,
      String offerId,
      int offerVersion,
      boolean incoming,
      boolean question,
      String localTaskId,
      String title,
      String summary,
      String returnScope,
      LocalDateTime dueAt,
      BigDecimal budget,
      Status status,
      int version,
      List<Action> actions,
      List<Receipt> history) {}

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "仅本团队的负责人和管理员可以管理协作");
  }

  private static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "记录已变化，请刷新后核对");
  }

  TeamSummaryDto manager(String actor, String team) {
    if (org.findHumanMember(team, actor)
        .filter(m -> "ACTIVE".equals(m.status()) && Set.of("OWNER", "ADMIN").contains(m.teamRole()))
        .isEmpty()) throw denied();
    var summary = org.requireActiveTeam(team);
    if (summary.directAgentId() != null || !projects.isContributor(summary.projectId(), actor))
      throw denied();
    return summary;
  }

  public List<Offer> offers(String actor, String team) {
    manager(actor, team);
    return db.offers(team);
  }

  public List<Pending> pending(String actor, String team) {
    if (!org.isTeamMember(team, actor)) throw denied();
    var t = org.requireActiveTeam(team);
    if (t.directAgentId() != null || !projects.isProjectMember(t.projectId(), actor))
      throw denied();
    return db.pending(team);
  }

  @Transactional
  public Offer pin(String actor, String team, String id, boolean pinned) {
    manager(actor, team);
    var offer = db.lock(id);
    if (offer == null || !team.equals(offer.callerId())) throw denied();
    if (db.pin(id, team, pinned) != 1) throw conflict();
    return db.offer(id);
  }

  @Transactional
  public Offer publish(String actor, String team, Publish input) {
    var owner = manager(actor, team);
    String caller = input.callerId();
    if (caller.equals(team) || !Set.of("ACTIVE", "PAUSED", "REVOKED").contains(input.status()))
      throw new BizException(CommonErrorCode.COMMON_4000, "不能向本团队授权或使用无效状态");
    if ("ACTIVE".equals(input.status())) {
      var audience = org.requireActiveTeam(caller);
      if (audience.directAgentId() != null || !owner.projectId().equals(audience.projectId()))
        throw denied();
    }
    var previous = db.find(team, caller);
    if (previous == null) {
      if (input.version() != 0 || !"ACTIVE".equals(input.status())) throw conflict();
      if (db.publish(
              new Offer(IdGenerator.nextId(), team, caller, input.purpose(), "ACTIVE", 1, false),
              actor)
          != 1) throw conflict();
    } else {
      var locked = db.lock(previous.id());
      if (locked.version() != input.version()
          || (!"ACTIVE".equals(input.status())
              && !"ACTIVE".equals(locked.status())
              && !("REVOKED".equals(input.status()) && "PAUSED".equals(locked.status()))))
        throw conflict();
      var next =
          new Offer(
              locked.id(),
              team,
              caller,
              input.purpose(),
              input.status(),
              input.version(),
              locked.pinned());
      if (db.change(next, actor) != 1) throw conflict();
      if ("REVOKED".equals(next.status())) {
        for (var r : db.open(next.id()))
          advance(
              r, Status.REVOKED, r.providerTaskId(), actor, team, "REVOKE", "接收方已撤销服务授权，停止此次协作");
      }
    }
    return db.find(team, caller);
  }

  private Card view(String team, Offer offer, Request r) {
    return view(team, offer, r, db.history(r.id()));
  }

  private Card view(String team, Offer offer, Request r, List<Receipt> receipts) {
    boolean incoming = team.equals(offer.providerId());
    boolean question = r.sourceTaskId() == null;
    return new Card(
        r.id(),
        r.offerId(),
        r.offerVersion(),
        incoming,
        question,
        incoming ? r.providerTaskId() : r.sourceTaskId(),
        r.title(),
        r.summary(),
        r.returnScope(),
        r.dueAt(),
        r.budget(),
        r.status(),
        r.version(),
        HandoffFlow.allowed(r.status(), incoming, question),
        receipts);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Card read(String actor, String team, String id) {
    manager(actor, team);
    String offerId = db.offerOf(team, id);
    if (offerId == null) throw denied();
    return view(team, db.offer(offerId), db.get(id));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Card> list(String actor, String team, int offset) {
    manager(actor, team);
    if (offset < 0) throw new BizException(CommonErrorCode.COMMON_4000);
    var offers = db.offers(team).stream().collect(Collectors.toMap(Offer::id, o -> o));
    var rows = db.list(team, offset);
    if (rows.isEmpty()) return List.of();
    var histories =
        db.histories(rows.stream().map(Request::id).toList()).stream()
            .collect(Collectors.groupingBy(Receipt::requestId));
    return rows.stream()
        .filter(r -> offers.containsKey(r.offerId()))
        .map(r -> view(team, offers.get(r.offerId()), r, histories.getOrDefault(r.id(), List.of())))
        .toList();
  }

  private void sourceTask(String team, String id) {
    var task =
        tasks
            .findTaskById(id)
            .filter(t -> t.teamId().equals(team))
            .orElseThrow(TeamHandoffs::denied);
    if (task.archived()
        || !Set.of("READY", "IN_PROGRESS", "BLOCKED").contains(task.status())
        || tasks.isTaskPausedOrCancelled(id))
      throw new BizException(CommonErrorCode.COMMON_4090, "该任务已关闭、暂停或不可委托");
    if (db.isDelegated(task.rootId()))
      throw new BizException(CommonErrorCode.COMMON_4090, "受托任务和其子任务不能继续转委托");
  }

  @Transactional
  public Card send(String actor, String team, Send input) {
    var caller = manager(actor, team);
    var offer = db.lock(input.offerId());
    if (offer == null || !team.equals(offer.callerId())) throw denied();
    var previous = db.previous(offer.id(), actor, input.clientKey());
    if (previous != null) {
      if (previous.offerVersion() != input.offerVersion()
          || !Objects.equals(previous.sourceTaskId(), input.sourceTaskId())
          || !previous.title().equals(input.title())
          || !previous.summary().equals(input.summary())
          || !previous.returnScope().equals(input.returnScope())
          || !Objects.equals(previous.dueAt(), input.dueAt())
          || previous.budget().compareTo(input.budget()) != 0) throw conflict();
      return view(team, offer, previous);
    }
    if (!"ACTIVE".equals(offer.status()) || input.offerVersion() != offer.version())
      throw conflict();
    if (!caller.projectId().equals(org.requireActiveTeam(offer.providerId()).projectId()))
      throw denied();
    if (input.dueAt() != null && !input.dueAt().isAfter(LocalDateTime.now(clock)))
      throw new BizException(CommonErrorCode.COMMON_4000, "期限必须晚于当前时间");
    if (input.sourceTaskId() != null) sourceTask(team, input.sourceTaskId());
    else if (input.budget().signum() != 0)
      throw new BizException(CommonErrorCode.COMMON_4000, "快速咨询不申请预算");
    var r =
        new Request(
            IdGenerator.nextId(),
            offer.id(),
            offer.version(),
            input.sourceTaskId(),
            null,
            input.title(),
            input.summary(),
            input.returnScope(),
            input.dueAt(),
            input.budget(),
            Status.SENT,
            1,
            actor,
            null);
    if (db.create(r, input.clientKey()) != 1)
      throw new BizException(CommonErrorCode.COMMON_4090, "该任务已有未结束的同队委托，请先查阅调用记录");
    db.append(IdGenerator.nextId(), r.id(), 1, team, "SEND", "已送达", actor);
    return view(team, offer, r);
  }

  private void advance(
      Request r,
      Status status,
      String task,
      String actor,
      String team,
      String action,
      String note) {
    if (db.advance(r, status, task, actor) != 1) throw conflict();
    db.append(IdGenerator.nextId(), r.id(), r.version() + 1, team, action, note, actor);
  }

  @Transactional
  public Card respond(String actor, String team, String id, Respond input) {
    manager(actor, team);
    String offerId = db.offerOf(team, id);
    if (offerId == null) throw denied();
    var offer = db.lock(offerId);
    var r = db.get(id);
    if (r.version() != input.version()) {
      // Replaying a lost response is safe only for the identical actor, side and payload.
      if (db.history(id).stream()
          .anyMatch(
              e ->
                  e.version() == input.version() + 1
                      && e.teamId().equals(team)
                      && e.createBy().equals(actor)
                      && e.action().equals(input.action().name())
                      && e.note().equals(input.note()))) return view(team, offer, r);
      throw conflict();
    }
    boolean incoming = team.equals(offer.providerId());
    var status = HandoffFlow.next(r.status(), incoming, r.sourceTaskId() == null, input.action());
    if (input.action() != Action.CANCEL
        && input.action() != Action.REJECT
        && input.action() != Action.FAIL) {
      org.requireActiveTeam(incoming ? offer.callerId() : offer.providerId());
    }
    String task = r.providerTaskId();
    if (input.action() == Action.ACCEPT) {
      sourceTask(offer.callerId(), r.sourceTaskId());
      if (r.dueAt() != null && !r.dueAt().isAfter(LocalDateTime.now(clock)))
        throw new BizException(CommonErrorCode.COMMON_4090, "委托已过期，请联系发起方重新委托");
      task =
          tasks
              .createTask(
                  new CreateTaskCommand(
                      team,
                      null,
                      r.title(),
                      r.summary(),
                      r.returnScope(),
                      null,
                      null,
                      null,
                      null,
                      "MEDIUM",
                      r.dueAt(),
                      false,
                      actor))
              .id();
    }
    advance(r, status, task, actor, team, input.action().name(), input.note());
    return view(team, offer, db.get(id));
  }
}
