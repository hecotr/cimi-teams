package com.cimi.teams.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cimi.teams.notification.application.NotificationRelay.Reminder;
import com.cimi.teams.notification.domain.NotifySettings.Channel;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class HttpsNotificationRelayTest {
  private static final String URL = "https://relay.example.test/notify";
  private final ObjectMapper json = new ObjectMapper();
  private final HttpClient client = mock(HttpClient.class);
  private final Reminder reminder =
      new Reminder("key-1", "user", Channel.EMAIL, "notice", "TODO", "zh-CN", true);

  @Test
  void requiresTrustedConfiguration() {
    var disabled = new HttpsNotificationRelay(json, "", "");
    assertThat(disabled.enabled()).isFalse();
    assertThatThrownBy(() -> disabled.send(reminder)).isInstanceOf(IllegalStateException.class);
    for (String url :
        List.of(
            "http://relay.example.test",
            "https://user@relay.example.test",
            URL + "?key=x",
            URL + "#fragment")) {
      assertThatThrownBy(() -> new HttpsNotificationRelay(json, url, "test", client))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> new HttpsNotificationRelay(json, URL, "", client))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void checksStatusAndPreservesDeliveryIdentity() throws Exception {
    var relay = new HttpsNotificationRelay(json, URL, "test", client);
    var request = ArgumentCaptor.forClass(HttpRequest.class);
    @SuppressWarnings("unchecked")
    HttpResponse<Void> response = mock(HttpResponse.class);
    when(response.statusCode()).thenReturn(302, 503, 202);
    when(client.<Void>send(request.capture(), any())).thenReturn(response);
    assertThatThrownBy(() -> relay.send(reminder)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> relay.send(reminder)).isInstanceOf(IllegalStateException.class);
    relay.send(reminder);
    assertThat(request.getAllValues())
        .hasSize(3)
        .allSatisfy(
            r -> {
              assertThat(r.uri().toString()).isEqualTo(URL);
              assertThat(r.method()).isEqualTo("POST");
              assertThat(r.headers().firstValue("Idempotency-Key")).contains("key-1");
              assertThat(r.headers().firstValue("Authorization")).contains("Bearer test");
            });
  }
}
