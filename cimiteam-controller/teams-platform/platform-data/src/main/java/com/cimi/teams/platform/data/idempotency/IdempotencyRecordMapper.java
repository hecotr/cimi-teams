package com.cimi.teams.platform.data.idempotency;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/** {@code idempotency_record} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface IdempotencyRecordMapper extends BaseMapper<IdempotencyRecordEntity> {

  /** 占用未使用的幂等键。并发竞争由部分唯一索引裁决，冲突返回 0，保留当前业务事务。 */
  @Insert(
      """
      INSERT INTO idempotency_record
        (id, idem_key, principal_id, request_hash, status, expires_at,
         is_delete, create_by, create_time, update_by, update_time)
      VALUES
        (#{id}, #{idemKey}, #{principalId}, #{requestHash}, #{status}, #{expiresAt},
         #{isDelete}, #{createBy}, #{createTime}, #{updateBy}, #{updateTime})
      ON CONFLICT (idem_key, principal_id) WHERE is_delete = 0 DO NOTHING
      """)
  int insertIfAbsent(IdempotencyRecordEntity record);
}
