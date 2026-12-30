package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** {@code im_message_send_dedup} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface MessageSendDedupMapper extends BaseMapper<MessageSendDedupEntity> {
  @Select("select 1 from pg_advisory_xact_lock(hashtextextended(#{key},0))")
  int lockSend(@Param("key") String key);
}
