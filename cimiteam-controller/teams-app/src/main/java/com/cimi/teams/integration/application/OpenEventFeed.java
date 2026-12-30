package com.cimi.teams.integration.application;

import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.workspace.api.ArtifactPublishedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OpenEventFeed {
  private final JdbcTemplate db;

  public OpenEventFeed(JdbcTemplate db) {
    this.db = db;
  }

  @EventListener
  @Transactional
  public void task(TaskStatusChangedEvent event) {
    publish(event.teamId(), event.eventId(), "TASK_STATUS", event.taskId(), event.toStatus());
  }

  @EventListener
  @Transactional
  public void artifact(ArtifactPublishedEvent event) {
    publish(event.teamId(), event.eventId(), "ARTIFACT_PUBLISHED", event.artifactVersionId(), null);
  }

  private void publish(String team, String event, String kind, String ref, String status) {
    // 先按固定顺序锁定订阅，再分配序号，避免并发提交使游标跳过较早的事件。
    var apps =
        db.queryForList(
            "select id from int_open_app where team_id=? and not revoked and is_delete=0 order by id for update",
            String.class,
            team);
    for (String app : apps)
      db.update(
          """
         insert into int_open_event(id,app_id,event_id,kind,ref_id,status)
         values(?,?,?,?,?,?) on conflict(app_id,event_id) do nothing
         """,
          IdGenerator.nextId(),
          app,
          event,
          kind,
          ref,
          status);
  }
}
