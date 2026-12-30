package com.cimi.teams.task.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 任务依赖表（{@code tk_task_dependency}）MyBatis-Plus Mapper。 */
@Mapper
public interface TaskDependencyMapper extends BaseMapper<TaskDependencyEntity> {}
