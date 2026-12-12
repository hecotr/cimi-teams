package com.cimi.teams.ops.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code ops_dead_letter} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface DeadLetterMapper extends BaseMapper<DeadLetterEntity> {}
