package com.cimi.teams.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.cimi.teams.integration.domain.PackWebhookDeliveryPolicy;
import com.cimi.teams.integration.domain.PackWebhookSigner;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PackWebhookTest {
  @Test
  void saturatesWithoutOverflow() {
    assertThat(PackWebhookDeliveryPolicy.nextRetryDelayMs(2, Long.MAX_VALUE)).isEqualTo(600000);
    assertThat(PackWebhookDeliveryPolicy.nextRetryDelayMs(11, 1000)).isEqualTo(600000);
    assertThat(PackWebhookDeliveryPolicy.nextRetryDelayMs(3, 1000)).isEqualTo(4000);
  }

  @Test
  void knownSignature() {
    assertThat(
            PackWebhookSigner.headerValue(
                "key",
                "The quick brown fox jumps over the lazy dog".getBytes(StandardCharsets.UTF_8)))
        .isEqualTo("sha256=f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
  }

  @Test
  void postsExactBytesAndRejectsRedirects() throws Exception {
    var server =
        com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    var received = new java.util.concurrent.atomic.AtomicReference<byte[]>();
    var header = new java.util.concurrent.atomic.AtomicReference<String>();
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            received.set(exchange.getRequestBody().readAllBytes());
            header.set(exchange.getRequestHeaders().getFirst(PackWebhookSigner.HEADER));
            exchange.sendResponseHeaders(
                exchange.getRequestURI().getPath().equals("/") ? 204 : 302, -1);
          }
        });
    server.start();
    try {
      var client = new com.cimi.teams.integration.application.RestClientPackWebhookClient();
      String url = "http://127.0.0.1:" + server.getAddress().getPort();
      String payload = "{\"name\":\"订单\"}";
      byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
      String signature = PackWebhookSigner.headerValue("secret", bytes);
      client.deliver(url + "/", signature, payload);
      assertThat(received.get()).isEqualTo(bytes);
      assertThat(header.get()).isEqualTo(signature);
      org.assertj.core.api.Assertions.assertThatThrownBy(
              () -> client.deliver(url + "/redirect", signature, payload))
          .hasMessageContaining("302");
    } finally {
      server.stop(0);
    }
  }
}
