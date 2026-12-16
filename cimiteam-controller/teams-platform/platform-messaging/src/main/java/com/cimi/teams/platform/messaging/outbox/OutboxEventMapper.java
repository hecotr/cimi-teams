package com.cimi.teams.platform.messaging.outbox;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** Outbox 事件表（{@code outbox_event}）MyBatis-Plus Mapper 接口。 */
@Mapper
public interface OutboxEventMapper extends BaseMapper<OutboxEventEntity> {}
