package com.cimi.teams.im.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * {@code im_conversation} 表 MyBatis-Plus Mapper。
 *
 * <p>{@code last_seq} 通过 PostgreSQL 行锁原子递增分配，不受乐观锁 {@code version} 约束。
 */
@Mapper
public interface ConversationMapper extends BaseMapper<ConversationEntity> {

  /**
   * 原子递增并返回指定会话的下一个消息序号 {@code last_seq}。
   *
   * @param conversationId 会话 ID
   * @return 分配后的新序号；会话不存在或已删除时返回 {@code null}
   */
  @Select(
      "UPDATE im_conversation "
          + "SET last_seq = last_seq + 1, update_time = now() "
          + "WHERE id = #{conversationId} AND is_delete = 0 "
          + "RETURNING last_seq")
  @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
  Long incrementAndGetLastSeq(@Param("conversationId") String conversationId);
}
