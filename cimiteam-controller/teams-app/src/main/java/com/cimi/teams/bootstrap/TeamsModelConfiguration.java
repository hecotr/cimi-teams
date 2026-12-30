package com.cimi.teams.bootstrap;

import java.net.URI;
import java.time.Duration;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TeamsModelConfiguration {
  @Bean
  @ConditionalOnProperty(name = "teams.router.model.enabled", havingValue = "true")
  ChatModel routingChatModel(
      @Value("${teams.router.model.url}") URI url,
      @Value("${teams.router.model.name}") String name,
      @Value("${teams.router.model.key}") String key) {
    return create(url, name, key, 96, 2);
  }

  @Bean
  @ConditionalOnProperty(name = "teams.design.model.enabled", havingValue = "true")
  ChatModel designChatModel(
      @Value("${teams.design.model.url}") URI url,
      @Value("${teams.design.model.name}") String name,
      @Value("${teams.design.model.key}") String key) {
    return create(url, name, key, 2048, 15);
  }

  private static ChatModel create(URI url, String name, String key, int tokens, int seconds) {
    if (url.getHost() == null
        || url.getUserInfo() != null
        || url.getQuery() != null
        || url.getFragment() != null
        || !("https".equals(url.getScheme())
            || ("http".equals(url.getScheme()) && "127.0.0.1".equals(url.getHost())))
        || name.isBlank()
        || key.isBlank()) throw new IllegalArgumentException("Invalid model configuration");
    var options =
        OpenAiChatOptions.builder()
            .baseUrl(url.toString())
            .apiKey(key)
            .model(name)
            .timeout(Duration.ofSeconds(seconds))
            .maxRetries(0)
            .maxTokens(tokens)
            .build();
    return OpenAiChatModel.builder().options(options).build();
  }
}
