package com.cimi.teams.router.application;

import com.cimi.teams.definition.api.WorkflowVersions;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.router.api.RoundtableTurnClosed;
import com.cimi.teams.router.domain.RouteDecision;
import com.cimi.teams.router.domain.RouteRuleCode;
import com.cimi.teams.router.domain.RoutingContext;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoundtableTurns {
  public record State(String status, long completedTurns, String waitingFor) {}

  private final JdbcTemplate db;
  private final WorkflowVersions versions;
  private final SessionFacade sessions;
  private final OrgFacade org;
  private final ApplicationEventPublisher events;

  public RoundtableTurns(
      JdbcTemplate db,
      WorkflowVersions versions,
      SessionFacade sessions,
      OrgFacade org,
      ApplicationEventPublisher events) {
    this.db = db;
    this.versions = versions;
    this.sessions = sessions;
    this.org = org;
    this.events = events;
  }

  @Transactional(rollbackFor = Exception.class)
  public RouteDecision route(
      TeamSessionDto session, RoutingContext context, RouteDecision ordinary) {
    boolean human = "HUMAN".equals(context.senderType());
    if (context.senderMemberId() == null
        || context.senderMemberId().isBlank()
        || !context.agentReadable()
        || !"NORMAL".equals(context.interactionMode())
        || "FAST_PATH".equals(context.causationType())
        || (!human && !"AGENT".equals(context.senderType()))
        || (human && !context.mentions().isEmpty())) return ordinary;
    String id = session.id();
    if (human)
      db.update(
          """
      insert into rt_roundtable(id,status,create_by,update_by) values(?,'RUNNING',?,?) on conflict do nothing
      """,
          id,
          context.senderMemberId(),
          context.senderMemberId());
    var state = load(id, true);
    if (state == null || !"RUNNING".equals(state.status()))
      return RouteDecision.none(RouteRuleCode.ROUNDTABLE_END, "圆桌未开始或已结束");
    long completed = state.completedTurns();
    if (state.waitingFor() != null) {
      if (human
          || !state.waitingFor().equals(context.senderMemberId())
          || !context.activeAgentMemberIds().contains(context.senderMemberId()))
        return RouteDecision.none(RouteRuleCode.ROUNDTABLE_WAIT, "等待指定参与者发言");
      events.publishEvent(new RoundtableTurnClosed(id));
      completed++;
    }
    var config = versions.roundtable(session.collabDefinitionVersionId());
    int size = config.participants().size();
    if (completed >= (long) size * config.rounds()) {
      update(id, "COMPLETED", completed, null, context.senderMemberId());
      return RouteDecision.none(RouteRuleCode.ROUNDTABLE_END, "已达到圆桌轮次上限");
    }
    String next = config.participants().get((int) (completed % size));
    if (!context.activeAgentMemberIds().contains(next)) {
      update(id, "INACTIVE", completed, null, context.senderMemberId());
      return RouteDecision.none(RouteRuleCode.ROUNDTABLE_END, "下一位参与者已停用");
    }
    update(id, "RUNNING", completed, next, context.senderMemberId());
    return RouteDecision.wakeSlow(
        RouteRuleCode.ROUNDTABLE_TURN,
        List.of(next),
        "圆桌第 " + (completed / size + 1) + " 轮，第 " + (completed % size + 1) + " 位");
  }

  public void blocked(String id) {
    db.update(
        "update rt_roundtable set status='GUARD_BLOCKED', waiting_for=null, update_time=now() where id=? and status='RUNNING'",
        id);
  }

  private State load(String id, boolean lock) {
    return db
        .query(
            "select status,completed_turns,waiting_for from rt_roundtable where id=? and is_delete=0"
                + (lock ? " for update" : ""),
            (rs, n) -> new State(rs.getString(1), rs.getLong(2), rs.getString(3)),
            id)
        .stream()
        .findFirst()
        .orElse(null);
  }

  private void update(String id, String status, long completed, String next, String actor) {
    db.update(
        "update rt_roundtable set status=?,completed_turns=?,waiting_for=?,update_by=?,update_time=now() where id=?",
        status,
        completed,
        next,
        actor,
        id);
  }

  private State authorized(String id, String actor, boolean ownerOnly) {
    var session = sessions.findTeamSessionById(id).orElseThrow(this::missing);
    var team = org.findTeamById(session.teamId()).orElseThrow(this::missing);
    if (!actor.equals(team.ownerUserId())
        && (ownerOnly
            || org.findHumanMember(session.teamId(), actor)
                .filter(m -> "ACTIVE".equals(m.status()))
                .isEmpty())) throw new BizException(CommonErrorCode.COMMON_4030, "无圆桌操作权限");
    var state = load(id, ownerOnly);
    if (state == null) throw missing();
    return state;
  }

  public State read(String id, String actor) {
    return authorized(id, actor, false);
  }

  @Transactional(rollbackFor = Exception.class)
  public State stop(String id, String actor) {
    var state = authorized(id, actor, true);
    if (!"RUNNING".equals(state.status())) return state;
    update(id, "STOPPED", state.completedTurns(), null, actor);
    events.publishEvent(new RoundtableTurnClosed(id));
    return new State("STOPPED", state.completedTurns(), null);
  }

  private BizException missing() {
    return new BizException(CommonErrorCode.COMMON_4040, "圆桌不存在");
  }
}
