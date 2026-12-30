package com.cimi.teams.project.application;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;
import java.util.TreeSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class PackMemberships {
  private final ProjectApplicationService projects;
  private final JdbcTemplate db;
  private final IamFacade iam;
  private final ObjectMapper json;

  public PackMemberships(
      ProjectApplicationService projects, JdbcTemplate db, IamFacade iam, ObjectMapper json) {
    this.projects = projects;
    this.db = db;
    this.iam = iam;
    this.json = json;
  }

  public record Snapshot(String packProject, long revision, List<String> userIds) {}

  public record Result(long revision, int added, int removed, boolean replayed) {}

  private record State(long revision, boolean identical) {}

  @Transactional
  public Result sync(String projectId, Snapshot input, String actor) {
    if (input.packProject() == null
        || input.packProject().isBlank()
        || input.revision() < 1
        || input.userIds() == null)
      throw new BizException(CommonErrorCode.COMMON_4000, "需要项目映射、正修订号和完整成员列表");
    var ids = new TreeSet<String>();
    for (String id : input.userIds()) {
      if (id == null || id.isBlank() || !id.equals(id.trim()))
        throw new BizException(CommonErrorCode.COMMON_4000, "成员标识无效");
      ids.add(id);
    }
    String roster = json.writeValueAsString(ids);
    var state =
        db
            .query(
                """
 select pack_revision,pack_roster=?::jsonb from prj_project
 where id=? and external_ref=? and is_delete=0 and status='ACTIVE' for update
 """,
                (rs, n) -> new State(rs.getLong(1), rs.getBoolean(2)),
                roster,
                projectId,
                input.packProject())
            .stream()
            .findFirst()
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030));
    if (!projects.hasProjectAdminRole(projectId, actor))
      throw new BizException(CommonErrorCode.COMMON_4030);
    if (input.revision() == state.revision() && state.identical())
      return new Result(input.revision(), 0, 0, true);
    if (input.revision() <= state.revision())
      throw new BizException(CommonErrorCode.COMMON_4091, "成员快照修订冲突");
    var managed =
        db.queryForList(
            "select user_id from prj_project_member where project_id=? and pack_managed and role='MEMBER' and is_delete=0 for update",
            String.class,
            projectId);
    int added = 0, removed = 0;
    for (String id : ids) {
      if (projects.isProjectMember(projectId, id)) continue;
      iam.requireActiveUser(id);
      var member =
          projects
              .addMembers(projectId, actor, false, List.of(new AddProjectMemberItem(id, "MEMBER")))
              .get(0);
      db.update("update prj_project_member set pack_managed=true where id=?", member.id());
      added++;
    }
    for (String id : managed)
      if (!ids.contains(id)) {
        projects.removeMember(projectId, id, actor, false);
        removed++;
      }
    db.update(
        "update prj_project set pack_revision=?,pack_roster=?::jsonb,update_by=?,update_time=now() where id=?",
        input.revision(),
        roster,
        actor,
        projectId);
    return new Result(input.revision(), added, removed, false);
  }
}
