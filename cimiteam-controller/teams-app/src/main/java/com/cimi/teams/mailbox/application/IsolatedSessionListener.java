package com.cimi.teams.mailbox.application;

import com.cimi.teams.session.api.MemberSessionIsolated;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class IsolatedSessionListener {
  private final JdbcTemplate db;

  public IsolatedSessionListener(JdbcTemplate db) {
    this.db = db;
  }

  @EventListener
  public void cancelReady(MemberSessionIsolated event) {
    db.update(
"""
update mb_mailbox_item set status='CANCELLED',result_note='GRANT_REVOKED',update_by=?,update_time=now(),version=version+1
where member_session_id=? and status='READY' and is_delete=0
""",
        event.actor(),
        event.memberSessionId());
  }
}
