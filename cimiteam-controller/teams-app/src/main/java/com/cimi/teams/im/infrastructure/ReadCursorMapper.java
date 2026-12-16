package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** {@code im_read_cursor} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface ReadCursorMapper extends BaseMapper<ReadCursorEntity> {
  @Insert(
      """
 insert into im_read_cursor(id,conversation_id,team_member_id,last_delivered_seq,create_by,update_by)
 values(#{id},#{conversation},#{member},#{seq},#{user},#{user})
 on conflict(conversation_id,team_member_id) where is_delete=0 do update
 set last_delivered_seq=excluded.last_delivered_seq,update_time=now(),update_by=excluded.update_by
 where im_read_cursor.last_delivered_seq<excluded.last_delivered_seq
 """)
  int deliver(
      @Param("id") String id,
      @Param("conversation") String conversation,
      @Param("member") String member,
      @Param("seq") long seq,
      @Param("user") String user);

  @Select(
      "select coalesce(max(last_delivered_seq),0) from im_read_cursor where conversation_id=#{conversation} and team_member_id=#{member} and is_delete=0")
  long delivered(@Param("conversation") String conversation, @Param("member") String member);
}
