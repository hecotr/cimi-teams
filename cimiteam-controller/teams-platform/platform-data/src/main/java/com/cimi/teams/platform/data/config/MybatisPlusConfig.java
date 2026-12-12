package com.cimi.teams.platform.data.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import com.cimi.teams.platform.data.idempotency.IdempotencyRecordMapper;
import com.cimi.teams.platform.data.idempotency.IdempotencyService;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * {@code platform-data} 自动配置类。
 *
 * <p>注册 MyBatis-Plus 分页插件（PostgreSQL 方言，单页上限 1000）、乐观锁插件、公共审计字段自动填充处理器与幂等存储服务。
 */
@AutoConfiguration(
    afterName = "com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration")
public class MybatisPlusConfig {

  /** 单页查询最大条数限制，防止无界分页拖垮数据库。 */
  private static final long MAX_PAGE_LIMIT = 1000L;

  /**
   * 注册 MyBatis-Plus 拦截器链（PostgreSQL 分页 + 乐观锁）。
   *
   * @return {@link MybatisPlusInterceptor} 实例
   */
  @Bean
  @ConditionalOnMissingBean
  public MybatisPlusInterceptor mybatisPlusInterceptor() {
    MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
    PaginationInnerInterceptor paginationInterceptor =
        new PaginationInnerInterceptor(DbType.POSTGRE_SQL);
    paginationInterceptor.setMaxLimit(MAX_PAGE_LIMIT);
    interceptor.addInnerInterceptor(paginationInterceptor);
    interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
    return interceptor;
  }

  /**
   * 注册公共审计字段自动填充处理器。
   *
   * @return {@link AuditMetaObjectHandler} 实例
   */
  @Bean
  @ConditionalOnMissingBean
  public AuditMetaObjectHandler auditMetaObjectHandler() {
    return new AuditMetaObjectHandler();
  }

  /**
   * 当容器存在 {@link IdempotencyRecordMapper} 时注册平台幂等存储服务。
   *
   * @param mapper 幂等记录 Mapper
   * @return {@link IdempotencyService} 实例
   */
  @Bean
  @ConditionalOnBean(SqlSessionFactory.class)
  @ConditionalOnMissingBean
  public IdempotencyService idempotencyService(IdempotencyRecordMapper mapper) {
    return new IdempotencyService(mapper);
  }
}
