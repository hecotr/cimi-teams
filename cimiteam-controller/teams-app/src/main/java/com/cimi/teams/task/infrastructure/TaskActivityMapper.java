package com.cimi.teams.task.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 任务活动与变更日志表（{@code tk_task_activity}）MyBatis-Plus Mapper。 */
@Mapper
public interface TaskActivityMapper extends BaseMapper<TaskActivityEntity> {}
