package com.cimi.teams.platform.data.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class MybatisPlusConfigTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(MybatisPlusConfig.class));

  @Test
  void registersInterceptorWithPostgresPaginationAndOptimisticLockAndAuditHandler() {
    contextRunner.run(
        context -> {
          assertThat(context).hasSingleBean(MybatisPlusInterceptor.class);
          assertThat(context).hasSingleBean(AuditMetaObjectHandler.class);

          MybatisPlusInterceptor interceptor = context.getBean(MybatisPlusInterceptor.class);
          assertThat(interceptor.getInterceptors())
              .hasSize(2)
              .anySatisfy(
                  inner -> {
                    assertThat(inner).isInstanceOf(PaginationInnerInterceptor.class);
                    PaginationInnerInterceptor pagination = (PaginationInnerInterceptor) inner;
                    assertThat(pagination.getDbType()).isEqualTo(DbType.POSTGRE_SQL);
                  })
              .anySatisfy(
                  inner -> assertThat(inner).isInstanceOf(OptimisticLockerInnerInterceptor.class));
        });
  }
}
