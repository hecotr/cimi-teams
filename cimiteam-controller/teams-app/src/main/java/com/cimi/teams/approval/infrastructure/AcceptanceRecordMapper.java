package com.cimi.teams.approval.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code ap_acceptance_record} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface AcceptanceRecordMapper extends BaseMapper<AcceptanceRecordEntity> {
  @org.apache.ibatis.annotations.Select(
      "select 1 from pg_advisory_xact_lock(hashtextextended(#{taskId},0))")
  int lockSubmissions(@org.apache.ibatis.annotations.Param("taskId") String taskId);
}
