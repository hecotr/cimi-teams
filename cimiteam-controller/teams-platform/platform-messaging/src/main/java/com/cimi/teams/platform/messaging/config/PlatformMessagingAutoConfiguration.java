package com.cimi.teams.platform.messaging.config;

import com.cimi.teams.platform.messaging.inbox.InboxRecordMapper;
import com.cimi.teams.platform.messaging.inbox.InboxService;
import com.cimi.teams.platform.messaging.outbox.OutboxEventMapper;
import com.cimi.teams.platform.messaging.outbox.OutboxRelay;
import com.cimi.teams.platform.messaging.outbox.OutboxService;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * {@code platform-messaging} 自动配置类。
 *
 * <p>按需装配 {@link OutboxService}、{@link OutboxRelay} 与 {@link InboxService}。所有 Bean 均声明 {@link
 * ConditionalOnBean} 与 {@link ConditionalOnMissingBean}，确保在缺少数据库或 Kafka 依赖的最小测试上下文中不产生启动冲突。
 */
@AutoConfiguration(
    afterName = {
      "com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration",
      "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration",
      "org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration"
    })
public class PlatformMessagingAutoConfiguration {

  /**
   * 当容器同时存在 {@link OutboxEventMapper} 与 {@link ObjectMapper} 时注册 {@link OutboxService}。
   *
   * @param mapper Outbox 事件 Mapper
   * @param objectMapper Jackson 序列化器
   * @return {@link OutboxService} 实例
   */
  @Bean
  @ConditionalOnBean({SqlSessionFactory.class, ObjectMapper.class})
  @ConditionalOnMissingBean
  public OutboxService outboxService(OutboxEventMapper mapper, ObjectMapper objectMapper) {
    return new OutboxService(mapper, objectMapper);
  }

  /**
   * 当容器同时存在 {@link OutboxService} 与 {@link KafkaTemplate} 时注册 {@link OutboxRelay}。
   *
   * @param outboxService Outbox 持久化服务
   * @param kafkaTemplate Kafka 发送模板
   * @return {@link OutboxRelay} 实例
   */
  @Bean
  @ConditionalOnBean({OutboxService.class, KafkaTemplate.class})
  @ConditionalOnMissingBean
  public OutboxRelay outboxRelay(
      OutboxService outboxService, KafkaTemplate<String, String> kafkaTemplate) {
    return new OutboxRelay(outboxService, kafkaTemplate);
  }

  /**
   * 当容器存在 {@link SqlSessionFactory} 时注册 {@link InboxService}。
   *
   * @param mapper Inbox 记录 Mapper
   * @return {@link InboxService} 实例
   */
  @Bean
  @ConditionalOnBean(SqlSessionFactory.class)
  @ConditionalOnMissingBean
  public InboxService inboxService(InboxRecordMapper mapper) {
    return new InboxService(mapper);
  }
}
