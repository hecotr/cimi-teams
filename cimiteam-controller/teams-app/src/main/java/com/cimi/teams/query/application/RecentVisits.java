package com.cimi.teams.query.application;

import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecentVisits {
  public enum Kind {
    TASK,
    CONVERSATION,
    ARTIFACT
  }

  public record Visit(Kind kind, String id, String teamId, String title, LocalDateTime visitedAt) {}

  private final JdbcTemplate db;
  private final OrgFacade org;
  private final TaskFacade tasks;
  private final WorkspaceFacade workspace;
  private final ImFacade im;

  public RecentVisits(
      JdbcTemplate db, OrgFacade org, TaskFacade tasks, WorkspaceFacade workspace, ImFacade im) {
    this.db = db;
    this.org = org;
    this.tasks = tasks;
    this.workspace = workspace;
    this.im = im;
  }

  private Optional<Visit> resolve(String user, Kind kind, String id, LocalDateTime at) {
    Optional<Visit> visit =
        switch (kind) {
          case TASK ->
              tasks.findTaskById(id).map(t -> new Visit(kind, id, t.teamId(), t.title(), at));
          case CONVERSATION ->
              im.visibleConversation(id, user)
                  .map(c -> new Visit(kind, id, c.teamId(), c.name(), at));
          case ARTIFACT ->
              workspace
                  .artifactRef(id)
                  .filter(
                      a ->
                          "TEAM".equals(a.visibility())
                              || ("TASK_MEMBERS".equals(a.visibility())
                                  && tasks
                                      .findTaskById(a.taskId())
                                      .filter(
                                          t ->
                                              a.teamId().equals(t.teamId())
                                                  && t.conversationId() != null
                                                  && im.visibleConversation(
                                                          t.conversationId(), user)
                                                      .isPresent())
                                      .isPresent()))
                  .map(a -> new Visit(kind, id, a.teamId(), a.name(), at));
        };
    return visit.filter(
        v ->
            org.findHumanMember(v.teamId(), user)
                .filter(m -> "ACTIVE".equals(m.status()))
                .isPresent());
  }

  @Transactional(rollbackFor = Exception.class)
  public void record(String user, Kind kind, String id) {
    if (resolve(user, kind, id, null).isEmpty())
      throw new BizException(CommonErrorCode.COMMON_4030, "无权访问该对象");
    db.queryForObject(
        "select 1 from pg_advisory_xact_lock(hashtextextended(?,0))",
        Integer.class,
        "VISITS:" + user);
    db.update(
        """
 insert into qry_recent_visit(id,user_id,kind,ref_id,create_by,update_by,update_time) values(?,?,?,?,?,?,clock_timestamp())
 on conflict(user_id,kind,ref_id) do update set update_time=clock_timestamp(),is_delete=0
 """,
        IdGenerator.nextId(),
        user,
        kind.name(),
        id,
        user,
        user);
    db.update(
        """
 delete from qry_recent_visit where id in (select id from qry_recent_visit where user_id=? order by update_time desc,id offset 20)
 """,
        user);
  }

  @Transactional(readOnly = true)
  public List<Visit> list(String user) {
    record Ref(Kind kind, String id, LocalDateTime at) {}
    return db
        .query(
            """
 select kind,ref_id,update_time from qry_recent_visit where user_id=? and is_delete=0 order by update_time desc,id limit 20
 """,
            (rs, n) ->
                new Ref(
                    Kind.valueOf(rs.getString(1)),
                    rs.getString(2),
                    rs.getTimestamp(3).toLocalDateTime()),
            user)
        .stream()
        .flatMap(r -> resolve(user, r.kind(), r.id(), r.at()).stream())
        .toList();
  }
}
