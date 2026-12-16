package com.cimi.teams.bootstrap;

import static org.assertj.core.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class TeamsModelConfigurationTest {
  @Test
  void rejectsRemotePlaintextAndMissingKey() {
    var config = new TeamsModelConfiguration();
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> config.routingChatModel(URI.create("http://gateway.invalid/v1"), "test", "test"));
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> config.routingChatModel(URI.create("https://gateway.invalid/v1"), "test", ""));
  }

  @Test
  void usesConfiguredGatewayAndModel() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var body = new AtomicReference<String>();
    var auth = new AtomicReference<String>();
    server.createContext(
        "/v1/chat/completions",
        exchange -> {
          try (exchange) {
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var result =
                """
      {"id":"chatcmpl-test","object":"chat.completion","created":1000,"model":"triage","choices":[{"index":0,"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}
      """
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, result.length);
            exchange.getResponseBody().write(result);
          }
        });
    server.start();
    try {
      var model =
          new TeamsModelConfiguration()
              .routingChatModel(
                  URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1"),
                  "triage",
                  "local-test");
      assertThat(model.call("sample")).isEqualTo("ok");
      assertThat(auth.get()).isEqualTo("Bearer local-test");
      assertThat(body.get()).contains("triage", "sample").doesNotContain("local-test");
    } finally {
      server.stop(0);
    }
  }
}
