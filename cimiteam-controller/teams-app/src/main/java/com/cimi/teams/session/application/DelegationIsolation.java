package com.cimi.teams.session.application;

import com.cimi.teams.grant.api.DelegationRevoked;
import com.cimi.teams.session.api.MemberSessionIsolated;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class DelegationIsolation {
  private final JdbcTemplate db;

  public DelegationIsolation(JdbcTemplate db) {
    this.db = db;
  }

  @EventListener
  public List<MemberSessionIsolated> isolate(DelegationRevoked event) {
    return db.query(
"""
update sess_member_session m set status='CLOSED',mcp_credential_hash=null,credential_worker_id=null,
credential_revoked_at=now(),isolated_reason='GRANT_REVOKED',version=m.version+1,update_time=now(),update_by=?
from sess_team_session s where s.id=m.team_session_id and s.team_id=? and s.root_task_id=? and m.team_member_id=?
and m.status in ('ACTIVE','PAUSED') and m.is_delete=0 returning m.id
""",
        (rs, n) -> new MemberSessionIsolated(rs.getString(1), event.actor()),
        event.actor(),
        event.teamId(),
        event.rootTaskId(),
        event.memberId());
  }

  @EventListener
  public List<MemberSessionIsolated> isolateResource(
      com.cimi.teams.grant.api.ResourceAccessRemoved event) {
    return db.query(
        """
      update sess_member_session set status='CLOSED',mcp_credential_hash=null,credential_worker_id=null,
        credential_revoked_at=now(),isolated_reason='GRANT_REVOKED',version=version+1,update_time=now(),update_by=?
      where id=? and status in ('ACTIVE','PAUSED') and is_delete=0 returning id
      """,
        (rs, n) -> new MemberSessionIsolated(rs.getString(1), event.actor()),
        event.actor(),
        event.memberSessionId());
  }
}
