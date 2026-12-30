package com.cimi.teams.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.cimi.teams.TeamsApplication;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.iam.api.SsoUserSyncCommand;
import com.cimi.teams.org.application.CreateTeamCommand;
import com.cimi.teams.org.application.OrgApplicationService;
import com.cimi.teams.project.application.CreateProjectCommand;
import com.cimi.teams.project.application.ProjectApplicationService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(
    classes = {TeamsApplication.class, TaskIdempotencyIT.TestIssuer.class},
    webEnvironment = WebEnvironment.RANDOM_PORT)
class TaskIdempotencyIT {

  private static final String KEY = "it-release-checklist";

  @Container @ServiceConnection
  static PostgreSQLContainer postgres =
      new PostgreSQLContainer("postgres:16-alpine").withUrlParam("stringtype", "unspecified");

  @Container @ServiceConnection
  static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.9.1");

  @Container
  @ServiceConnection(name = "redis")
  static GenericContainer<?> redis =
      new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

  // Only this isolated application context trusts tokens issued for its fresh database.
  @TestConfiguration(proxyBeanMethods = false)
  static class TestIssuer {
    @Bean
    SecretKey signingKey() throws java.security.NoSuchAlgorithmException {
      return KeyGenerator.getInstance("HmacSHA256").generateKey();
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey signingKey) {
      return NimbusJwtDecoder.withSecretKey(signingKey).build();
    }
  }

  @LocalServerPort int port;
  @Autowired SecretKey signingKey;
  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;
  @Autowired IamFacade iam;
  @Autowired ProjectApplicationService projects;
  @Autowired OrgApplicationService teams;
  @Autowired ObjectMapper json;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void concurrentIdenticalPostsCreateOneTaskAndRejectChangedPayload() throws Exception {
    String user =
        iam.syncUserFromSso(
                new SsoUserSyncCommand(
                    "it-release", "it.release", "Release", null, null, null, "QA", true))
            .id();
    var project =
        projects.createProject(user, new CreateProjectCommand("IDEM_IT", "发布验收", null, null));
    String team =
        teams
            .createTeam(user, false, new CreateTeamCommand(project.id(), "发布小组", null, null, null))
            .id();

    var claims =
        JwtClaimsSet.builder().subject(user).expiresAt(Instant.now().plusSeconds(180)).build();
    String token =
        NimbusJwtEncoder.withSecretKey(signingKey)
            .algorithm(MacAlgorithm.HS256)
            .build()
            .encode(JwtEncoderParameters.from(claims))
            .getTokenValue();
    String title = "核对发布清单";
    var original = createRequest(token, team, title);
    var attempts = concurrentPosts(original);

    String id = null;
    for (var attempt : attempts) {
      var response = attempt.get(35, TimeUnit.SECONDS);
      if (response.statusCode() == 409) {
        assertResponse(response, 409, "COMMON_4091");
      } else {
        var created = assertResponse(response, 200, "OK");
        assertThat(created.path("title").asString()).isEqualTo(title);
        String returnedId = created.path("id").asString();
        assertThat(returnedId).isNotBlank();
        if (id == null) id = returnedId;
        assertThat(returnedId).isEqualTo(id);
      }
    }
    assertThat(id).as("At least one request must create the task").isNotBlank();

    var replay = assertResponse(client.send(original, BodyHandlers.ofString()), 200, "OK");
    assertThat(replay.path("id").asString()).isEqualTo(id);
    var changed = createRequest(token, team, "不同的清单");
    assertResponse(client.send(changed, BodyHandlers.ofString()), 409, "COMMON_4092");

    // A rejected payload must neither create another task nor replace the original snapshot.
    var afterConflict = assertResponse(client.send(original, BodyHandlers.ofString()), 200, "OK");
    assertThat(afterConflict).isEqualTo(replay);
    assertThat(jdbc.queryForList("select id from tk_task where team_id=?", String.class, team))
        .containsExactly(id);
    assertThat(
            jdbc.queryForList(
                """
                select response_body->>'id' from idempotency_record
                where principal_id=? and idem_key=? and is_delete=0 and status='DONE' and response_code=200
                """,
                String.class,
                user,
                KEY))
        .containsExactly(id);
  }

  private HttpRequest createRequest(String token, String team, String title) {
    var body = json.writeValueAsString(Map.of("teamId", team, "title", title, "autoStart", false));
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/tasks"))
        .timeout(Duration.ofSeconds(30))
        .header("Authorization", "Bearer " + token)
        .header("Idempotency-Key", KEY)
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build();
  }

  private List<CompletableFuture<HttpResponse<String>>> concurrentPosts(HttpRequest request)
      throws Exception {
    // Hold the winner at its task INSERT, after reserving the key but before commit.
    // Require a conflicting waiter or a fast response (e.g. COMMON_4091) before releasing it.
    try (var gate = dataSource.getConnection()) {
      gate.setAutoCommit(false);
      try (var sql = gate.createStatement()) {
        sql.execute("lock table tk_task in share mode");
        var calls =
            IntStream.range(0, 4)
                .mapToObj(i -> client.sendAsync(request, BodyHandlers.ofString()))
                .toList();
        await()
            .atMost(Duration.ofSeconds(15))
            .until(
                () -> calls.stream().anyMatch(CompletableFuture::isDone) || hasCompetingWriter());
        return calls;
      } finally {
        gate.rollback();
      }
    }
  }

  private boolean hasCompetingWriter() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
            select exists (
              select 1 from pg_locks creator
              join pg_locks duplicate on creator.pid = any(pg_blocking_pids(duplicate.pid))
              where creator.relation='tk_task'::regclass
                and not creator.granted and not duplicate.granted
            )
            """,
            Boolean.class));
  }

  private JsonNode assertResponse(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode())
        .as("POST /api/v1/tasks: %s", response.body())
        .isEqualTo(status);
    var body = json.readTree(response.body());
    assertThat(body.path("code").asString()).isEqualTo(code);
    return body.path("data");
  }
}
