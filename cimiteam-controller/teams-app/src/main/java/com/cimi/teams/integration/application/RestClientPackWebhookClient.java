package com.cimi.teams.integration.application;

import com.cimi.teams.integration.domain.PackWebhookSigner;
import java.time.Duration;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** 基于 {@link RestClient} 的 Pack Webhook 投递实现（OP-007）。 */
@Component
public class RestClientPackWebhookClient implements PackWebhookClient {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
  private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

  private final RestClient client;

  public RestClientPackWebhookClient() {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(CONNECT_TIMEOUT);
    factory.setReadTimeout(READ_TIMEOUT);
    this.client = RestClient.builder().requestFactory(factory).build();
  }

  @Override
  public void deliver(String url, String signature, String payload) {
    client
        .post()
        .uri(java.net.URI.create(url))
        .header(PackWebhookSigner.HEADER, signature)
        .contentType(MediaType.APPLICATION_JSON)
        .body(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8))
        .retrieve()
        .onStatus(
            status -> !status.is2xxSuccessful(),
            (request, response) -> {
              throw new IllegalStateException("Webhook HTTP " + response.getStatusCode().value());
            })
        .toBodilessEntity();
  }
}
