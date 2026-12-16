package com.cimi.teams.notification.application;

import com.cimi.teams.notification.domain.NotifySettings;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class NotificationPreferences {
  public record Versioned(int version, NotifySettings settings) {}

  private final JdbcTemplate db;
  private final ObjectMapper json;

  public NotificationPreferences(JdbcTemplate db, ObjectMapper json) {
    this.db = db;
    this.json = json;
  }

  public Versioned read(String user) {
    return db
        .query(
            "select version,settings::text from nt_preference where user_id=? and is_delete=0",
            (rs, i) ->
                new Versioned(rs.getInt(1), json.readValue(rs.getString(2), NotifySettings.class)),
            user)
        .stream()
        .findFirst()
        .orElseGet(() -> new Versioned(0, NotifySettings.defaults()));
  }

  @Transactional
  public Versioned save(String user, Versioned input) {
    if (input == null || input.settings() == null || input.version() < 0)
      throw new BizException(CommonErrorCode.COMMON_4000);
    input.settings().validate();
    var payload = json.writeValueAsString(input.settings());
    int changes =
        input.version() == 0
            ? db.update(
                """
     insert into nt_preference(id,user_id,settings,create_by,update_by)
     values(?,?,cast(? as jsonb),?,?) on conflict(user_id) do nothing
     """,
                IdGenerator.nextId(),
                user,
                payload,
                user,
                user)
            : db.update(
                """
       update nt_preference set settings=cast(? as jsonb),version=version+1,update_by=?,update_time=now()
       where user_id=? and version=? and is_delete=0
       """,
                payload,
                user,
                user,
                input.version());
    if (changes != 1) throw new BizException(CommonErrorCode.COMMON_4090, "个人设置已更新，请刷新");
    return read(user);
  }
}
