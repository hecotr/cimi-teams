package com.cimi.teams.definition.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code def_collab_definition} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface CollabDefinitionMapper extends BaseMapper<CollabDefinitionEntity> {
  @org.apache.ibatis.annotations.Select(
      "select * from def_collab_definition where id=#{id} and team_id=#{teamId} and is_delete=0 and status='ACTIVE'")
  CollabDefinitionEntity activeForTeam(
      @org.apache.ibatis.annotations.Param("id") String id,
      @org.apache.ibatis.annotations.Param("teamId") String teamId);
}
