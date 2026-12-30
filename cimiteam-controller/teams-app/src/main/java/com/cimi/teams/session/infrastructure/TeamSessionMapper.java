package com.cimi.teams.session.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code sess_team_session} 表 MyBatis-Plus Mapper 接口。 */
@Mapper
public interface TeamSessionMapper extends BaseMapper<TeamSessionEntity> {
  @org.apache.ibatis.annotations.Options(
      flushCache = org.apache.ibatis.annotations.Options.FlushCachePolicy.TRUE,
      useCache = false)
  @org.apache.ibatis.annotations.Select(
      "select 1 from pg_advisory_xact_lock(hashtextextended(#{key},0))")
  int lockConversation(@org.apache.ibatis.annotations.Param("key") String key);
}
