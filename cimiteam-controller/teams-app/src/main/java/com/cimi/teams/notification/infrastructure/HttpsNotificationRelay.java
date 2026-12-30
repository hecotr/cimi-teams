package com.cimi.teams.notification.infrastructure;

import com.cimi.teams.notification.application.NotificationRelay;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class HttpsNotificationRelay implements NotificationRelay {
  private final HttpClient client;
  private final ObjectMapper json;
  private final URI endpoint;
  private final String token;

  @org.springframework.beans.factory.annotation.Autowired
  public HttpsNotificationRelay(
      ObjectMapper json,
      @Value("${teams.notification.relay-url:}") String url,
      @Value("${teams.notification.relay-token:}") String token) {
    this(
        json,
        url,
        token,
        url.isBlank()
            ? null
            : HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
  }

  HttpsNotificationRelay(ObjectMapper json, String url, String token, HttpClient client) {
    this.client = client;
    this.json = json;
    this.token = token;
    endpoint = url.isBlank() ? null : URI.create(url);
    if (endpoint != null
        && (!"https".equalsIgnoreCase(endpoint.getScheme())
            || endpoint.getHost() == null
            || endpoint.getUserInfo() != null
            || endpoint.getFragment() != null
            || endpoint.getQuery() != null
            || token.isBlank())) throw new IllegalArgumentException("外部通知需配置 HTTPS 地址和独立访问令牌");
  }

  @Override
  public boolean enabled() {
    return endpoint != null;
  }

  @Override
  public void send(Reminder reminder) {
    if (!enabled()) throw new IllegalStateException("外部通知未配置");
    var request =
        HttpRequest.newBuilder(endpoint)
            .timeout(Duration.ofSeconds(5))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", reminder.deliveryId())
            .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(reminder)))
            .build();
    try {
      int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
      if (status < 200 || status >= 300) throw new IllegalStateException("外部通知未受理");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("外部通知中断", e);
    } catch (IOException e) {
      throw new IllegalStateException("外部通知连接失败", e);
    }
  }
}
