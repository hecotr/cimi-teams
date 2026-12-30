package com.cimi.teams.workbench.application;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class WorkbenchViews {
  public enum Section {
    PREFERENCES,
    WORKSPACE,
    DIRECTORY,
    DRAFTS,
    SESSIONS,
    TASKS,
    RESOURCES,
    ROUTINES,
    REVIEWS,
    ACTIVITY
  }

  public record View(int version, JsonNode content) {}

  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final IamFacade accounts;
  private final ProjectFacade projects;

  public WorkbenchViews(
      JdbcTemplate db, ObjectMapper json, IamFacade accounts, ProjectFacade projects) {
    this.db = db;
    this.json = json;
    this.accounts = accounts;
    this.projects = projects;
  }

  private void authorize(String user, String project) {
    accounts.requireActiveUser(user);
    if (!project.isEmpty() && !projects.isProjectMember(project, user))
      throw new BizException(CommonErrorCode.COMMON_4030, "无法访问此工作空间");
  }

  public Map<Section, View> read(String user, String project) {
    authorize(user, project);
    var views = new EnumMap<Section, View>(Section.class);
    db.query(
        """
        select section,version,content::text from wb_user_view
        where user_id=? and project_id=? and is_delete=0
        """,
        row -> {
          views.put(
              Section.valueOf(row.getString(1)),
              new View(row.getInt(2), json.readTree(row.getString(3))));
        },
        user,
        project);
    return views;
  }

  @Transactional
  public Map<Section, Integer> save(String user, String project, Map<Section, View> changes) {
    authorize(user, project);
    if (changes == null || changes.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4000);
    var versions = new EnumMap<Section, Integer>(Section.class);
    for (var section : Section.values()) {
      if (!changes.containsKey(section)) continue;
      var view = changes.get(section);
      if (project.isEmpty() != (section == Section.PREFERENCES)
          || view == null
          || view.version() < 0
          || view.content() == null
          || !view.content().isObject())
        throw new BizException(CommonErrorCode.COMMON_4000, "无效的工作台设置");
      var content = json.writeValueAsString(view.content());
      if (content.length() > 4_194_304)
        throw new BizException(CommonErrorCode.COMMON_4000, "内容过大，请分开保存附件");
      int written =
          view.version() == 0
              ? db.update(
                  """
              insert into wb_user_view (id,user_id,project_id,section,content,create_by,update_by)
              values (?,?,?,?,cast(? as jsonb),?,?) on conflict(user_id,project_id,section) do nothing
              """,
                  IdGenerator.nextId(),
                  user,
                  project,
                  section.name(),
                  content,
                  user,
                  user)
              : db.update(
                  """
              update wb_user_view set content=cast(? as jsonb), version=version+1, update_time=now(), update_by=?
              where user_id=? and project_id=? and section=? and version=? and is_delete=0
              """,
                  content,
                  user,
                  user,
                  project,
                  section.name(),
                  view.version());
      if (written != 1) throw new BizException(CommonErrorCode.COMMON_4090, "另一窗口已修改工作台，请刷新后继续");
      versions.put(section, view.version() + 1);
    }
    return versions;
  }
}
