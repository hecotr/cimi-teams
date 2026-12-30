package com.cimi.teams.workbench.application;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.task.api.TaskFacade;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class ProjectLibrary {
  public enum Kind {
    FILE,
    RESOURCE,
    GOAL,
    MEMORY
  }

  public record Edit(int revision, String teamId, String taskId, JsonNode content) {}

  public record Entry(Kind kind, String key, String owner, String modifier, Edit value) {}

  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final IamFacade accounts;
  private final ProjectFacade projects;
  private final OrgFacade teams;
  private final TaskFacade tasks;

  public ProjectLibrary(
      JdbcTemplate db,
      ObjectMapper json,
      IamFacade accounts,
      ProjectFacade projects,
      OrgFacade teams,
      TaskFacade tasks) {
    this.db = db;
    this.json = json;
    this.accounts = accounts;
    this.projects = projects;
    this.teams = teams;
    this.tasks = tasks;
  }

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "没有该资源的访问权限");
  }

  private static BizException conflict() {
    return new BizException(CommonErrorCode.COMMON_4090, "版本已变更，请刷新后核对再保存");
  }

  private Entry entry(ResultSet row, int index) throws SQLException {
    return new Entry(
        Kind.valueOf(row.getString("kind")),
        row.getString("client_key"),
        row.getString("owner_id"),
        row.getString("create_by"),
        new Edit(
            row.getInt("revision"),
            row.getString("team_id"),
            row.getString("task_id"),
            json.readTree(row.getString("content"))));
  }

  @Transactional(readOnly = true)
  public List<Entry> list(String project, String user) {
    accounts.requireActiveUser(user);
    if (!projects.isProjectMember(project, user)) throw denied();
    var admin = projects.hasProjectAdminRole(project, user);
    var rows =
        db.query(
            """
      select * from wb_library_revision where project_id=? order by kind,client_key,revision desc
      """,
            this::entry,
            project);
    var allowedTeams = new HashMap<String, Boolean>();
    var visibility = new HashMap<String, Boolean>();
    var goalAccess = new HashMap<String, Boolean>();
    var result = new ArrayList<Entry>();
    var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
    for (var row : rows) {
      var value = row.value();
      if (value.teamId() != null
          && !allowedTeams.computeIfAbsent(value.teamId(), id -> teams.isTeamMember(id, user)))
        continue;
      if (row.kind() == Kind.GOAL) {
        boolean readable = readableGoal(project, user, value.content(), allowedTeams);
        if (!goalAccess.computeIfAbsent(row.key(), k -> readable) || !readable) continue;
      }
      if (row.kind() == Kind.RESOURCE && !admin && !user.equals(row.owner())) {
        boolean published =
            "已发布".equals(value.content().path("status").asString(""))
                && inDate(value.content(), today);
        // A hidden latest revision revokes access to the entire publication.
        if (!visibility.computeIfAbsent(row.key(), k -> published) || !published) continue;
      }
      result.add(row);
    }
    return result;
  }

  private boolean inDate(JsonNode content, java.time.LocalDate today) {
    var expiry = content.path("expiry").asString("");
    if (expiry.isEmpty()) return true;
    try {
      return !java.time.LocalDate.parse(expiry).isBefore(today);
    } catch (java.time.format.DateTimeParseException e) {
      return false;
    }
  }

  private boolean readableGoal(
      String project, String user, JsonNode content, java.util.Map<String, Boolean> allowedTeams) {
    for (var link : content.path("taskIds")) {
      var task = tasks.findTaskById(link.asString("")).orElse(null);
      if (task == null
          || !allowedTeams.computeIfAbsent(
              task.teamId(),
              id ->
                  teams.isTeamMember(id, user)
                      && teams
                          .findTeamById(id)
                          .map(t -> project.equals(t.projectId()))
                          .orElse(false))) return false;
    }
    return true;
  }

  private void checkGoal(String project, String user, Edit edit) {
    var content = edit.content();
    var kind = content.path("kind").asString("");
    if (!List.of("有限目标", "长期职责").contains(kind)
        || !List.of("进行中", "已暂停", "已结束").contains(content.path("status").asString(""))
        || content.path("metric").asString("").isBlank()
        || !content.path("taskIds").isArray()
        || content.path("taskIds").size() > 200
        || !content.path("routineIds").isArray()
        || edit.teamId() != null
        || edit.taskId() != null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请核对目标类型、状态、指标和关联项");
    }
    if ("有限目标".equals(kind)) {
      try {
        java.time.LocalDate.parse(content.path("due").asString(""));
      } catch (java.time.format.DateTimeParseException e) {
        throw new BizException(CommonErrorCode.COMMON_4000, "请填写有效的目标期限");
      }
    }
    if (!readableGoal(project, user, content, new HashMap<>())) throw denied();
  }

  private void checkMemory(String user, boolean admin, Edit edit) {
    var state = edit.content().path("state").asString("");
    String expiry = edit.content().path("expiry").asString("");
    if (edit.teamId() == null
        || edit.taskId() != null
        || !List.of("待确认", "已确认", "已停用", "已拒绝").contains(state)
        || edit.content().path("text").asString("").isBlank()
        || edit.content().path("text").asString("").length() > 4096) {
      throw new BizException(CommonErrorCode.COMMON_4000, "团队记忆内容或状态无效");
    }
    if (!expiry.isEmpty()) {
      try {
        java.time.LocalDate.parse(expiry);
      } catch (java.time.format.DateTimeParseException e) {
        throw new BizException(CommonErrorCode.COMMON_4000, "请填写有效的记忆到期日");
      }
    }
    var member = teams.findHumanMember(edit.teamId(), user).orElseThrow(ProjectLibrary::denied);
    if (!"ACTIVE".equals(member.status()) || "OBSERVER".equals(member.teamRole())) throw denied();
    if (edit.revision() == 0 && "待确认".equals(state)) return;
    if (!admin && !List.of("OWNER", "ADMIN").contains(member.teamRole())) throw denied();
  }

  @Transactional
  public Entry append(String project, String user, Kind kind, String key, Edit edit) {
    accounts.requireActiveUser(user);
    projects.requireActiveProject(project);
    if (!projects.isContributor(project, user)) throw denied();
    boolean admin = projects.hasProjectAdminRole(project, user);
    if (edit == null
        || edit.revision() < 0
        || !key.matches("[a-zA-Z0-9_-]{1,64}")
        || edit.content() == null
        || !edit.content().isObject()
        || edit.content().path("title").asString("").isBlank()
        || edit.content().has("history")
        || edit.content().has("owner")
        || edit.content().has("modifier"))
      throw new BizException(CommonErrorCode.COMMON_4000, "缺少名称或版本信息");
    if (kind == Kind.MEMORY) checkMemory(user, admin, edit);
    if (kind == Kind.GOAL) checkGoal(project, user, edit);
    if (kind == Kind.RESOURCE
        && !admin
        && !"待审核".equals(edit.content().path("status").asString(""))
        && !"草稿".equals(edit.content().path("status").asString(""))) throw denied();
    if (edit.taskId() != null
        && (edit.teamId() == null
            || !tasks
                .findTaskById(edit.taskId())
                .map(t -> t.teamId().equals(edit.teamId()))
                .orElse(false))) throw denied();
    if (edit.teamId() != null
        && (!teams.findTeamById(edit.teamId()).map(t -> project.equals(t.projectId())).orElse(false)
            || !teams.isTeamMember(edit.teamId(), user))) throw denied();
    var previous =
        db.query(
            """
      select * from wb_library_revision where project_id=? and kind=? and client_key=? order by revision desc limit 1
      """,
            this::entry,
            project,
            kind.name(),
            key);
    String owner = user;
    if (!previous.isEmpty()) {
      var prior = previous.get(0);
      owner = prior.owner();
      if (kind == Kind.GOAL
          && !readableGoal(project, user, prior.value().content(), new HashMap<>())) throw denied();
      if ((kind != Kind.MEMORY && !admin && !user.equals(owner))
          || !Objects.equals(prior.value().teamId(), edit.teamId())
          || !Objects.equals(prior.value().taskId(), edit.taskId())) throw denied();
      if (prior.value().revision() != edit.revision()) {
        if (prior.value().revision() == edit.revision() + 1
            && prior.modifier().equals(user)
            && prior.value().content().equals(edit.content())) return prior;
        throw conflict();
      }
    } else if (edit.revision() != 0) throw conflict();
    String body = json.writeValueAsString(edit.content());
    if (body.length() > 1048576) throw new BizException(CommonErrorCode.COMMON_4000, "单个版本超过保存限制");
    int version = edit.revision() + 1;
    var created =
        db.update(
            """
        insert into wb_library_revision(project_id,kind,client_key,revision,owner_id,team_id,task_id,content,create_by)
        values(?,?,?,?,?,?,?,cast(? as jsonb),?) on conflict do nothing
        """,
            project,
            kind.name(),
            key,
            version,
            owner,
            edit.teamId(),
            edit.taskId(),
            body,
            user);
    if (created == 0) throw conflict();
    return new Entry(
        kind, key, owner, user, new Edit(version, edit.teamId(), edit.taskId(), edit.content()));
  }
}
