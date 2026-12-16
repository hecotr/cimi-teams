package com.cimi.teams.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.cimi.teams.TeamsApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
// 在容器停止前关闭 Spring，Modulith 销毁时仍需查询 PostgreSQL。
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(classes = TeamsApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class ApplicationStartupIT {

  @Container @ServiceConnection
  static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

  @Container @ServiceConnection
  static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.9.1");

  @Container
  @ServiceConnection(name = "redis")
  static GenericContainer<?> redis =
      new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

  @LocalServerPort int port;

  @Autowired JdbcTemplate jdbc;

  @Test
  void startsWithAllRolesAndReportsHealthy() {
    var response =
        RestClient.create("http://localhost:" + port)
            .get()
            .uri("/actuator/health")
            .retrieve()
            .toEntity(String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).contains("\"status\":\"UP\"");
  }

  @Test
  void appliesFrameworkTableBaseline() {
    var tables =
        jdbc.queryForList(
            "select table_name from information_schema.tables where table_schema = 'public'",
            String.class);

    assertThat(tables).contains("scheduled_tasks", "shedlock", "event_publication");
  }

  @Test
  void rejectsUnauthenticatedApiCalls() {
    var status =
        RestClient.create("http://localhost:" + port)
            .get()
            .uri("/api/v1/anything")
            .exchange((request, res) -> res.getStatusCode());

    assertThat(status).isEqualTo(HttpStatus.UNAUTHORIZED);
  }
}
