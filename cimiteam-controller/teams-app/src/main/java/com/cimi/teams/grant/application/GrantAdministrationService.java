package com.cimi.teams.grant.application;

import com.cimi.teams.grant.api.GrantAdministration;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GrantAdministrationService implements GrantAdministration {
  private final ResourceGrants resources;
  private final Delegations delegations;
  private final JdbcTemplate db;

  public GrantAdministrationService(
      ResourceGrants resources, Delegations delegations, JdbcTemplate db) {
    this.resources = resources;
    this.delegations = delegations;
    this.db = db;
  }

  public List<Entry> active() {
    return db.query(
        """
 select 'TEAM',id,team_id,resource,operation,create_by from gr_team_resource where is_delete=0
 union all select 'DELEGATION',id,team_id,connector,operation,create_by from gr_delegation
 where is_delete=0 and revoked_at is null and expired_at is null and expires_at>now() order by 3,1,2
 """,
        (rs, n) ->
            new Entry(
                Type.valueOf(rs.getString(1)),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6)));
  }

  @Transactional
  public void revoke(Type type, String id, String team, String actor) {
    if (type == Type.TEAM) resources.removeResource(team, id, actor);
    else delegations.removeDelegation(id, actor, team);
  }
}
