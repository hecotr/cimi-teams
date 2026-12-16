package com.cimi.teams.audit.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** {@code aud_audit_log} 表 MyBatis-Plus Mapper。 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLogEntity> {}
