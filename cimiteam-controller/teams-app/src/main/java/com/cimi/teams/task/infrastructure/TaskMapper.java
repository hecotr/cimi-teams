package com.cimi.teams.task.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** 任务表（{@code tk_task}）MyBatis-Plus Mapper。 */
@Mapper
public interface TaskMapper extends BaseMapper<TaskEntity> {

  /**
   * 原子 CAS 并发认领任务（TK-021）。
   *
   * <p>仅当任务当前无执行者、处于 {@code BACKLOG} 或 {@code READY} 状态且未逻辑删除时更新成功。
   *
   * @param taskId 任务 ID
   * @param assigneeMemberId 认领者成员 ID
   * @param operatorId 操作人 ID
   * @return 影响行数（1 表示认领成功，0 表示已被他人认领或状态不可认领）
   */
  @Update(
      "UPDATE tk_task SET assignee_member_id = #{assigneeMemberId}, status = 'IN_PROGRESS', "
          + "started_at = COALESCE(started_at, NOW()), version = version + 1, "
          + "update_by = #{operatorId}, update_time = NOW() "
          + "WHERE id = #{taskId} AND assignee_member_id IS NULL "
          + "AND status IN ('BACKLOG', 'READY') AND is_delete = 0")
  int casClaimTask(
      @Param("taskId") String taskId,
      @Param("assigneeMemberId") String assigneeMemberId,
      @Param("operatorId") String operatorId);
}
