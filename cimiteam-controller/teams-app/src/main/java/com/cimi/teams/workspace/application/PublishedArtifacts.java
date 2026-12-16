package com.cimi.teams.workspace.application;

import com.cimi.teams.workspace.api.ArtifactIndex;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class PublishedArtifacts implements ArtifactIndex {
  private final NamedParameterJdbcTemplate db;

  PublishedArtifacts(NamedParameterJdbcTemplate db) {
    this.db = db;
  }

  public List<Item> find(
      String team, Collection<String> visibleTasks, String onlyTask, String keyword, int limit) {
    var params =
        new MapSqlParameterSource()
            .addValue("team", team)
            .addValue("q", keyword)
            .addValue("n", Math.min(100, Math.max(1, limit)));
    String scope = "visibility='TEAM'";
    if (!visibleTasks.isEmpty()) {
      scope += " or (visibility='TASK_MEMBERS' and task_id in (:tasks))";
      params.addValue("tasks", visibleTasks);
    }
    String filter = "";
    if (onlyTask != null) {
      filter = " and task_id=:task";
      params.addValue("task", onlyTask);
    }
    return db.query(
        """
   select id,task_id,name,latest_version_no from ws_artifact
   where team_id=:team and is_delete=0 and latest_version_no>0 and strpos(lower(name),lower(:q))>0
   """
            + " and ("
            + scope
            + ")"
            + filter
            + " order by update_time desc,id limit :n",
        params,
        (rs, i) -> new Item(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4)));
  }
}
