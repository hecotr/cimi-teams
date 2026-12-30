package com.cimi.teams.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.TeamsApplication;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.iam.api.SsoUserSyncCommand;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.application.CreateProjectCommand;
import com.cimi.teams.project.application.ProjectApplicationService;
import com.cimi.teams.workbench.application.ProjectLibrary;
import com.cimi.teams.workbench.application.ProjectLibrary.Edit;
import com.cimi.teams.workbench.application.ProjectLibrary.Kind;
import com.cimi.teams.workbench.application.WorkbenchViews;
import com.cimi.teams.workbench.application.WorkbenchViews.Section;
import com.cimi.teams.workbench.application.WorkbenchViews.View;
import java.util.Map;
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
import tools.jackson.databind.ObjectMapper;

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

  @Autowired WorkbenchViews views;
  @Autowired ProjectLibrary library;
  @Autowired IamFacade iam;
  @Autowired ProjectApplicationService projects;
  @Autowired ObjectMapper json;

  private String createUser(String name) {
    return iam.syncUserFromSso(
            new SsoUserSyncCommand("sso-" + name, name, name, null, null, null, "QA", true))
        .id();
  }

  @Test
  void isolatesProjectDraftsAndRejectsStaleWritesAtomically() {
    var owner = createUser("views.owner");
    var visitor = createUser("views.visitor");
    var project =
        projects.createProject(owner, new CreateProjectCommand("VIEW_IT", "协作空间", null, null)).id();
    var draft = new View(0, json.createObjectNode().put("topic", "交接清单"));
    assertThat(views.save(owner, project, Map.of(Section.DRAFTS, draft)))
        .containsEntry(Section.DRAFTS, 1);
    assertThatThrownBy(() -> views.read(visitor, project)).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> views.save(visitor, project, Map.of(Section.DRAFTS, draft)))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> views.save(owner, "", Map.of(Section.DRAFTS, draft)))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                views.save(owner, project, Map.of(Section.DIRECTORY, draft, Section.DRAFTS, draft)))
        .isInstanceOf(BizException.class);
    assertThat(views.read(owner, project)).containsOnlyKeys(Section.DRAFTS);
    assertThat(views.save(owner, project, Map.of(Section.DRAFTS, new View(1, draft.content()))))
        .containsEntry(Section.DRAFTS, 2);
    views.save(owner, "", Map.of(Section.PREFERENCES, draft));
    assertThat(views.read(visitor, "")).isEmpty();
  }

  @Test
  void libraryKeepsImmutableVersionsAndScopesReads() {
    var owner = createUser("library.owner");
    var other = createUser("library.other");
    var project =
        projects.createProject(owner, new CreateProjectCommand("LIB_IT", "资源库", null, null)).id();
    var one =
        new Edit(0, null, null, json.createObjectNode().put("title", "回滚步骤").put("content", "灰度"));
    var first = library.append(project, owner, Kind.FILE, "checklist", one);
    assertThat(library.append(project, owner, Kind.FILE, "checklist", one)).isEqualTo(first);
    var next = json.createObjectNode().put("title", "回滚步骤").put("content", "灰度复验");
    assertThatThrownBy(
            () ->
                library.append(
                    project, owner, Kind.FILE, "checklist", new Edit(0, null, null, next)))
        .isInstanceOf(BizException.class);
    var second =
        library.append(project, owner, Kind.FILE, "checklist", new Edit(1, null, null, next));
    assertThat(library.list(project, owner)).containsExactly(second, first);
    assertThatThrownBy(() -> library.list(project, other)).isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                library.append(
                    project, owner, Kind.FILE, "checklist", new Edit(2, "other", null, next)))
        .isInstanceOf(BizException.class);
  }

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
