package com.cimi.teams.platform.messaging.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.cimi.teams.platform.messaging.inbox.InboxRecordMapper;
import com.cimi.teams.platform.messaging.inbox.InboxService;
import com.cimi.teams.platform.messaging.outbox.OutboxEventMapper;
import com.cimi.teams.platform.messaging.outbox.OutboxRelay;
import com.cimi.teams.platform.messaging.outbox.OutboxService;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class PlatformMessagingAutoConfigurationTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(PlatformMessagingAutoConfiguration.class));

  @Test
  void shouldNotRegisterBeansWhenDependenciesAreAbsent() {
    contextRunner.run(
        context -> {
          assertThat(context).doesNotHaveBean(OutboxService.class);
          assertThat(context).doesNotHaveBean(OutboxRelay.class);
          assertThat(context).doesNotHaveBean(InboxService.class);
        });
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldRegisterAllBeansWhenRequiredDependenciesExist() {
    contextRunner
        .withBean(SqlSessionFactory.class, () -> mock(SqlSessionFactory.class))
        .withBean(OutboxEventMapper.class, () -> mock(OutboxEventMapper.class))
        .withBean(InboxRecordMapper.class, () -> mock(InboxRecordMapper.class))
        .withBean(ObjectMapper.class, () -> JsonMapper.builder().build())
        .withBean(KafkaTemplate.class, () -> mock(KafkaTemplate.class))
        .run(
            context -> {
              assertThat(context).hasSingleBean(OutboxService.class);
              assertThat(context).hasSingleBean(OutboxRelay.class);
              assertThat(context).hasSingleBean(InboxService.class);
            });
  }

  @Test
  void shouldBackOffWhenUserDefinesCustomInboxService() {
    InboxRecordMapper mapper = mock(InboxRecordMapper.class);
    InboxService custom = new InboxService(mapper);

    contextRunner
        .withBean(SqlSessionFactory.class, () -> mock(SqlSessionFactory.class))
        .withBean(InboxRecordMapper.class, () -> mapper)
        .withBean(InboxService.class, () -> custom)
        .run(
            context -> {
              assertThat(context).hasSingleBean(InboxService.class);
              assertThat(context.getBean(InboxService.class)).isSameAs(custom);
            });
  }
}
