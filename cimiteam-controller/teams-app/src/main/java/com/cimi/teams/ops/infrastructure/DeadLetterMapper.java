package com.cimi.teams.ops.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code ops_dead_letter} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface DeadLetterMapper extends BaseMapper<DeadLetterEntity> {
  @org.apache.ibatis.annotations.Select(
      "select * from ops_dead_letter where id=#{id} and is_delete=0 for update")
  DeadLetterEntity lock(@org.apache.ibatis.annotations.Param("id") String id);
}
