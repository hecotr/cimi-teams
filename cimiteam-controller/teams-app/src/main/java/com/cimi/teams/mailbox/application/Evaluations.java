package com.cimi.teams.mailbox.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.im.api.EvaluationMessageReader;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.session.api.SessionFacade;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Deterministic checks on existing Teams receipts. No model calls, task writes or message sends.
 */
@Service
public class Evaluations {
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final OrgFacade org;
  private final ProjectFacade projects;
  private final MailboxFacade mailbox;
  private final SessionFacade sessions;
  private final EvaluationMessageReader messages;
  private final AuditFacade audit;

  public Evaluations(
      JdbcTemplate db,
      ObjectMapper json,
      OrgFacade org,
      ProjectFacade projects,
      MailboxFacade mailbox,
      SessionFacade sessions,
      EvaluationMessageReader messages,
      AuditFacade audit) {
    this.db = db;
    this.json = json;
    this.org = org;
    this.projects = projects;
    this.mailbox = mailbox;
    this.sessions = sessions;
    this.messages = messages;
    this.audit = audit;
  }

  private static BizException invalid(String message) {
    return new BizException(CommonErrorCode.COMMON_4000, message);
  }

  private static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "评测状态已变化，请刷新后核对");
  }

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "无权访问这项评测或原始回执");
  }

  public record Rule(String required, String forbidden, Long maxActiveMs) {
    void validate() {
      if ((required == null || required.isBlank())
          && (forbidden == null || forbidden.isBlank())
          && maxActiveMs == null) throw invalid("请至少设置一项检查条件");
      for (String text : new String[] {required, forbidden}) {
        if (text != null && (text.length() > 128 || !text.equals(text.strip())))
          throw invalid("检查文本不应有首尾空格且不能超过 128 字");
      }
      if (maxActiveMs != null && maxActiveMs < 1) throw invalid("时长上限应为正整数");
    }

    String check(String output, Long activeMs) {
      if (required != null && !required.isEmpty() && !output.contains(required))
        return "MISSING_TEXT";
      if (forbidden != null && !forbidden.isEmpty() && output.contains(forbidden))
        return "FORBIDDEN_TEXT";
      if (maxActiveMs != null && activeMs == null) return "UNKNOWN";
      if (maxActiveMs != null && activeMs > maxActiveMs) return "SLOW";
      return "PASS";
    }
  }

  public record Definition(
      String title, String reason, List<String> activationIds, Rule baseline, Rule candidate) {
    void validate() {
      if (title == null
          || title.isBlank()
          || title.length() > 96
          || reason == null
          || reason.isBlank()
          || reason.length() > 512) throw invalid("请填写评测名称和改进依据");
      if (activationIds == null
          || activationIds.isEmpty()
          || activationIds.size() > 10
          || activationIds.stream().anyMatch(id -> id == null || id.isBlank() || id.length() > 64)
          || activationIds.stream().distinct().count() != activationIds.size())
        throw invalid("请选择 1 至 10 条不同的回执");
      if (baseline == null || candidate == null) throw invalid("缺少对照规则或候选规则");
      baseline.validate();
      candidate.validate();
      if (baseline.equals(candidate)) throw invalid("候选规则与对照规则相同");
    }
  }

  public record Change(
      String action, int version, String note, Integer count, Integer hours, Integer minutes) {
    int trialMinutes() {
      if (hours != null && minutes == null && hours >= 1 && hours <= 168) return hours * 60;
      if (minutes != null && hours == null && minutes >= 1 && minutes <= 10080) return minutes;
      throw invalid("试用时长应为 1 分钟至 7 天，请只选择一种时间单位");
    }
  }

  public record Sample(
      String activationId,
      String messageId,
      String output,
      Long activeMs,
      Long inputTokens,
      Long outputTokens,
      String baseline,
      String candidate) {}

  public record Record(
      String id,
      String title,
      String author,
      String status,
      int version,
      LocalDateTime created,
      LocalDateTime updated,
      Integer trialCount,
      LocalDateTime trialEnd,
      String reviewer,
      String reviewNote) {}

  public record Board(
      List<Record> records, boolean writable, boolean owner, String adoptedId, Rule defaultRule) {}

  public record Detail(
      Record record, Definition definition, List<Sample> original, List<Sample> trial) {}

  private record Row(
      Record record, Definition definition, LocalDateTime trialStart, LocalDateTime stopped) {}

  private record Access(boolean writable, boolean owner) {}

  private static LocalDateTime now() {
    return LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
  }

  private Access access(String team, String actor, boolean write) {
    var member =
        org.findHumanMember(team, actor)
            .filter(m -> "ACTIVE".equals(m.status()))
            .orElseThrow(Evaluations::denied);
    var identity = org.requireActiveTeam(team);
    if (!projects.isProjectMember(identity.projectId(), actor)) throw denied();
    boolean writable =
        !"OBSERVER".equals(member.teamRole())
            && projects.isContributor(identity.projectId(), actor);
    if (write && !writable) throw denied();
    return new Access(writable, actor.equals(identity.ownerUserId()));
  }

  private Row row(ResultSet rs, int index) throws SQLException {
    Definition d = json.readValue(rs.getString("definition"), Definition.class);
    return new Row(
        new Record(
            rs.getString("id"),
            d.title(),
            rs.getString("create_by"),
            rs.getString("status"),
            rs.getInt("version"),
            rs.getObject("create_time", LocalDateTime.class),
            rs.getObject("update_time", LocalDateTime.class),
            rs.getObject("trial_count", Integer.class),
            rs.getObject("trial_end", LocalDateTime.class),
            rs.getString("reviewer"),
            rs.getString("review_note")),
        d,
        rs.getObject("trial_start", LocalDateTime.class),
        rs.getObject("stopped_at", LocalDateTime.class));
  }

  private Row load(String team, String id) {
    return db
        .query(
            "select * from mb_evaluation where team_id=? and id=? and is_delete=0",
            this::row,
            team,
            id)
        .stream()
        .findFirst()
        .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040));
  }

  // Bound the read-only observation window by both time and completed public discussion turns.
  private List<String> trialIds(String team, Row row) {
    if (row.trialStart() == null) return List.of();
    LocalDateTime end = row.record().trialEnd();
    if (row.stopped() != null && row.stopped().isBefore(end)) end = row.stopped();
    return db.queryForList(
        """
      select id from mb_activation where team_id=? and task_id is null and status='SUCCEEDED'
       and final_message_id is not null and is_delete=0 and claimed_at>=? and ended_at<?
       order by ended_at,id limit ?
      """,
        String.class,
        team,
        row.trialStart(),
        end,
        row.record().trialCount());
  }

  private Record effective(Row row, List<String> ids) {
    var r = row.record();
    if (!"TRIAL".equals(r.status()) || (r.trialEnd().isAfter(now()) && ids.size() < r.trialCount()))
      return r;
    return new Record(
        r.id(),
        r.title(),
        r.author(),
        "FINISHED",
        r.version(),
        r.created(),
        r.updated(),
        r.trialCount(),
        r.trialEnd(),
        r.reviewer(),
        r.reviewNote());
  }

  @Transactional(readOnly = true)
  public Board list(String team, String actor) {
    var rights = access(team, actor, false);
    var rows =
        db.query(
            "select * from mb_evaluation where team_id=? and is_delete=0 order by create_time desc limit 200",
            this::row,
            team);
    var records =
        rows.stream()
            .map(
                x ->
                    "TRIAL".equals(x.record().status())
                        ? effective(x, trialIds(team, x))
                        : x.record())
            .toList();
    var selected =
        db
            .query(
                "select * from mb_evaluation where team_id=? and status='ADOPTED' and is_delete=0 order by adopted_at desc limit 1",
                this::row,
                team)
            .stream()
            .findFirst()
            .orElse(null);
    return new Board(
        records,
        rights.writable(),
        rights.owner(),
        selected == null ? null : selected.record().id(),
        selected == null ? null : selected.definition().candidate());
  }

  private List<Sample> samples(String team, String actor, Definition d, List<String> ids) {
    List<Sample> result = new ArrayList<>();
    for (var id : ids) {
      var a = mailbox.getActivationDetail(id).activation();
      if (!team.equals(a.teamId())) throw denied();
      if (!"SUCCEEDED".equals(a.status()) || a.finalMessageId() == null)
        throw invalid("只支持已完成且有正式回复的执行记录");
      var session =
          sessions
              .findTeamSessionById(a.teamSessionId())
              .filter(x -> team.equals(x.teamId()))
              .orElseThrow(Evaluations::denied);
      var message = messages.read(session.conversationId(), a.finalMessageId(), actor);
      if (!id.equals(message.activationId())
          || !"NORMAL".equals(message.status())
          || !"CONVERSATION".equals(message.visibilityScope())
          || message.contentText() == null
          || message.interrupted()) throw denied();
      String output = message.contentText();
      result.add(
          new Sample(
              id,
              message.id(),
              output,
              a.activeExecMs(),
              a.inputTokens(),
              a.outputTokens(),
              d.baseline().check(output, a.activeExecMs()),
              d.candidate().check(output, a.activeExecMs())));
    }
    return result;
  }

  @Transactional(readOnly = true)
  public Detail detail(String team, String id, String actor) {
    access(team, actor, false);
    var row = load(team, id);
    var ids = trialIds(team, row);
    var d = row.definition();
    return new Detail(
        effective(row, ids),
        d,
        samples(team, actor, d, d.activationIds()),
        samples(team, actor, d, ids));
  }

  private void lock(String team) {
    db.queryForObject(
        "select 1 from pg_advisory_xact_lock(hashtextextended(?,0))",
        Integer.class,
        "evaluation:" + team);
  }

  private void log(String actor, String team, String id, String action, int version) {
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "evaluation." + action,
            "EVALUATION",
            id,
            team,
            "版本 " + version,
            null,
            "WEB",
            null,
            "SUCCESS"));
  }

  @Transactional
  public Detail create(String team, String key, Definition d, String actor) {
    access(team, actor, true);
    if (key == null || key.isBlank() || key.length() > 64) throw invalid("缺少评测请求编号");
    d.validate();
    lock(team);
    var existing =
        db.query(
            "select * from mb_evaluation where team_id=? and request_key=? and create_by=? and is_delete=0",
            this::row,
            team,
            key,
            actor);
    if (!existing.isEmpty()) {
      var row = existing.get(0);
      if (!row.definition().equals(d)) throw conflict();
      return detail(team, row.record().id(), actor);
    }
    var original = samples(team, actor, d, d.activationIds());
    var id = IdGenerator.nextId();
    var time = now();
    db.update(
        """
      insert into mb_evaluation(id,team_id,request_key,definition,status,create_by,update_by,create_time,update_time)
      values(?,?,?,cast(? as jsonb),'PENDING',?,?,?,?)
      """,
        id,
        team,
        key,
        json.writeValueAsString(d),
        actor,
        actor,
        time,
        time);
    log(actor, team, id, "create", 1);
    return new Detail(load(team, id).record(), d, original, List.of());
  }

  @Transactional
  public Detail change(String team, String id, Change input, String actor) {
    var rights = access(team, actor, true);
    lock(team);
    var row = load(team, id);
    var prior = effective(row, trialIds(team, row));
    String action = input.action();
    if (!rights.owner()
        && !"APPROVE".equals(action)
        && !"REJECT".equals(action)
        && !("WITHDRAW".equals(action)
            && "PENDING".equals(prior.status())
            && actor.equals(prior.author()))) throw denied();
    if (input.version() != prior.version()) throw conflict();
    var now = now();
    String next;
    String note = prior.reviewNote();
    String reviewer = prior.reviewer();
    var start = row.trialStart();
    var end = prior.trialEnd();
    var count = prior.trialCount();
    LocalDateTime adopted = null;
    LocalDateTime stopped = null;
    switch (action == null ? "" : action) {
      case "APPROVE", "REJECT" -> {
        if (!"PENDING".equals(prior.status())) throw conflict();
        if (actor.equals(prior.author()))
          throw new BizException(CommonErrorCode.COMMON_4030, "请由另一位有协作权限的团队成员复核");
        note = input.note();
        if (note == null || note.isBlank() || note.length() > 512) throw invalid("请填写复核意见");
        reviewer = actor;
        next = "APPROVE".equals(action) ? "APPROVED" : "REJECTED";
      }
      case "START" -> {
        if (!"APPROVED".equals(prior.status())) throw conflict();
        count = input.count();
        if (count == null || count < 1 || count > 10) throw invalid("试用限 1 至 10 次新讨论执行");
        int minutes = input.trialMinutes();
        var active =
            db.query(
                "select * from mb_evaluation where team_id=? and status='TRIAL' and trial_end>? and is_delete=0",
                this::row,
                team,
                now);
        if (active.stream().anyMatch(x -> "TRIAL".equals(effective(x, trialIds(team, x)).status())))
          throw conflict();
        start = now;
        end = now.plusMinutes(minutes);
        next = "TRIAL";
      }
      case "ADOPT" -> {
        if (!"FINISHED".equals(prior.status()) || trialIds(team, row).isEmpty()) throw conflict();
        adopted = now;
        next = "ADOPTED";
      }
      case "WITHDRAW" -> {
        if (Set.of("REJECTED", "WITHDRAWN").contains(prior.status())) throw conflict();
        next = "WITHDRAWN";
        stopped = now;
      }
      default -> throw invalid("不支持的评测操作");
    }
    int changed =
        db.update(
            """
      update mb_evaluation set status=?,review_note=?,reviewer=?,trial_start=?,trial_end=?,trial_count=?,
        adopted_at=?,stopped_at=?,version=version+1,update_time=?,update_by=?
      where team_id=? and id=? and version=? and is_delete=0
      """,
            next,
            note,
            reviewer,
            start,
            end,
            count,
            adopted,
            stopped,
            now,
            actor,
            team,
            id,
            input.version());
    if (changed != 1) throw conflict();
    log(actor, team, id, action.toLowerCase(java.util.Locale.ROOT), prior.version() + 1);
    return detail(team, id, actor);
  }
}
