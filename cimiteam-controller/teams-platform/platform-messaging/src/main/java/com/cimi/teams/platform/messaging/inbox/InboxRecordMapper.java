package com.cimi.teams.platform.messaging.inbox;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** Inbox 消费幂等记录表（{@code inbox_record}）MyBatis-Plus Mapper 接口。 */
@Mapper
public interface InboxRecordMapper extends BaseMapper<InboxRecordEntity> {}
