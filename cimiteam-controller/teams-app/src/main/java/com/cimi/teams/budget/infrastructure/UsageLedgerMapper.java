package com.cimi.teams.budget.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code bg_usage_ledger} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface UsageLedgerMapper extends BaseMapper<UsageLedgerEntity> {
  @org.apache.ibatis.annotations.Select(
      """
     <script>
     select count(*) filter (where kind='TURN') as turns,
            coalesce(sum(active_exec_ms),0)::bigint as active_ms,
            coalesce(sum(input_tokens+output_tokens),0)::bigint as tokens
       from bg_usage_ledger
      where is_delete=0 and create_time &gt;= #{since} and team_id in
      <foreach item="id" collection="teams" open="(" separator="," close=")">#{id}</foreach>
     </script>
     """)
  com.cimi.teams.budget.api.BudgetFacade.Consumption consumption(
      @org.apache.ibatis.annotations.Param("teams") java.util.List<String> teams,
      @org.apache.ibatis.annotations.Param("since") java.time.LocalDateTime since);
}
