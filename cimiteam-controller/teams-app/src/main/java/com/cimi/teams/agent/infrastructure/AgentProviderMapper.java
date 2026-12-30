package com.cimi.teams.agent.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code agt_provider} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface AgentProviderMapper extends BaseMapper<AgentProviderEntity> {
  @org.apache.ibatis.annotations.Select(
      """
    select exists(select 1 from agt_provider where code=#{code} and status='ACTIVE'
     and is_delete=0 and capabilities @> '{"yieldSuspend":true}'::jsonb)
    """)
  boolean supportsSuspend(@org.apache.ibatis.annotations.Param("code") String code);
}
