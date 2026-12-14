package com.cimi.teams.mailbox.application;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProgressMonitor {
  private final JdbcTemplate db;
  private final ApprovalFacade approvals;

  public ProgressMonitor(JdbcTemplate db, ApprovalFacade approvals) {
    this.db = db;
    this.approvals = approvals;
  }

  private record Stalled(String task, String team, String owner, int version) {}

  @Transactional
  public int scan() {
    var rows =
        db.query(
            """
 select t.id,t.team_id,o.owner_user_id,t.version from tk_task t join org_team o on o.id=t.team_id
 where t.is_delete=0 and not t.archived and t.status in ('READY','IN_PROGRESS') and o.is_delete=0 and o.status<>'ARCHIVED'
 and not exists(select 1 from ap_human_todo h where h.task_id=t.id and h.target_type='STALLED_TASK'
 and h.is_delete=0 and (h.target_version=t.version or h.status='OPEN'))
 and (select a.ended_at from mb_activation a where a.task_id=t.id and a.is_delete=0 and a.status='SUCCEEDED'
 and a.ended_at is not null order by a.ended_at desc offset 2 limit 1)>greatest(t.update_time,
 (select max(w.update_time) from ws_artifact w where w.task_id=t.id and w.is_delete=0),
 (select max(e.create_time) from ev_event_store e where e.task_id=t.id and e.type='file.changed'),
 (select max(k.update_time) from im_message_mark k join im_message m on m.id=k.message_id
 where m.conversation_id=t.conversation_id and k.kind='DECISION' and k.is_delete=0 and m.is_delete=0))
 order by t.update_time,t.id limit 50 for update of t skip locked
 """,
            (r, n) -> new Stalled(r.getString(1), r.getString(2), r.getString(3), r.getInt(4)));
    for (var row : rows)
      approvals.createTodo(
          new CreateHumanTodoCommand(
              "GENERAL_APPROVAL",
              "连续三轮未发现任务进展，请人工介入",
              "{\"successfulTurns\":3}",
              row.team(),
              null,
              row.task(),
              "STALLED_TASK",
              row.task(),
              row.version(),
              null,
              null,
              row.owner(),
              null,
              null,
              null,
              "system"));
    return rows.size();
  }
}
