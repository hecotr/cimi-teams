package com.cimi.teams.org.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code org_team} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface TeamMapper extends BaseMapper<TeamEntity> {
  @org.apache.ibatis.annotations.Select(
      "select owner_user_id from org_team where id=#{id} and is_delete=0 and status='ACTIVE' for share")
  String lockActiveOwner(@org.apache.ibatis.annotations.Param("id") String id);
}
