package com.cimi.teams.project.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** {@code prj_project} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface ProjectMapper extends BaseMapper<ProjectEntity> {
  @Update(
      """
    <script>
    update prj_join_request set status='CANCELLED',update_time=now(),update_by=#{actor}
    where project_id=#{project} and status='PENDING' and is_delete=0
    <if test="user != null">and user_id=#{user}</if>
    </script>
    """)
  int cancelRequests(
      @Param("project") String project, @Param("user") String user, @Param("actor") String actor);
}
