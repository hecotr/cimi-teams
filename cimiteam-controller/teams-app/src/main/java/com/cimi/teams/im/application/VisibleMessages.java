package com.cimi.teams.im.application;

import com.cimi.teams.im.api.MessageIndex;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class VisibleMessages implements MessageIndex {
  private final JdbcTemplate db;

  VisibleMessages(JdbcTemplate db) {
    this.db = db;
  }

  private static final String MEMBERSHIP =
      """
   from im_conversation c join im_conversation_member m on c.id=m.conversation_id
   where c.team_id=? and m.team_member_id=? and c.is_delete=0 and m.is_delete=0 and m.status='ACTIVE'
   and c.history_visibility in ('ALL','SINCE_JOIN')
   """;

  public List<Scope> humanScopes(String team, String user, String member) {
    return db.query(
        "select c.id,case when c.history_visibility='ALL' then 0 else m.joined_seq end "
            + MEMBERSHIP
            + " and m.member_type='HUMAN' and m.user_id=?",
        (rs, i) -> new Scope(rs.getString(1), team, member, rs.getLong(2)),
        team,
        member,
        user);
  }

  public boolean agentCanRead(String team, String member, String conversation) {
    return Boolean.TRUE.equals(
        db.queryForObject(
            "select exists(select 1 "
                + MEMBERSHIP
                + " and c.id=? and c.status='ACTIVE' and c.agents_can_read and m.member_type='AGENT')",
            Boolean.class,
            team,
            member,
            conversation));
  }

  public List<Hit> search(
      String team, String member, String conversation, boolean agent, String keyword, int limit) {
    String filter =
        agent
            ? " and m.member_type='AGENT' and c.status='ACTIVE' and c.agents_can_read and c.id=?"
            : " and m.member_type='HUMAN'";
    var args = new java.util.ArrayList<Object>(List.of(team, member));
    if (agent) args.add(conversation);
    args.add(keyword);
    args.add(Math.max(1, Math.min(100, limit)));
    return db.query(
        "select msg.id,msg.conversation_id,msg.seq,msg.content_text from (select c.id,c.history_visibility,m.joined_seq "
            + MEMBERSHIP
            + filter
            + """
   ) visible join im_message msg on msg.conversation_id=visible.id
   where msg.is_delete=0 and msg.status='NORMAL' and msg.visibility_scope='CONVERSATION'
   and (visible.history_visibility='ALL' or msg.seq>=visible.joined_seq)
   and strpos(lower(msg.content_text),lower(?))>0
   """
            + (agent ? " and msg.agent_readable and msg.interaction_mode<>'ASIDE'" : "")
            + " order by msg.create_time desc,msg.seq desc,msg.id limit ?",
        (rs, i) -> new Hit(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getString(4)),
        args.toArray());
  }
}
