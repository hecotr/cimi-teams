package com.cimi.teams.router.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.router.api.RouteDecisionDto;
import com.cimi.teams.router.api.RouterFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link RouterController} REST 接口与角色装配单元测试。 */
class RouterControllerTest {

  private RouterFacade routerFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    routerFacade = mock(RouterFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    ImFacade im = mock(ImFacade.class);
    when(im.visibleConversation("conv-1", "u1"))
        .thenReturn(Optional.of(new ImFacade.ConversationRef("team", "本组")));
    RouterController controller = new RouterController(routerFacade, currentUserResolver, im);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void routeHistoryRequiresActiveConversationMembership() throws Exception {
    mockMvc
        .perform(get("/api/v1/conversations/other/route-decisions"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("COMMON_4030"));
  }

  @Test
  void controllerIsGatedByApiRole() {
    ConditionalOnTeamsRole annotation =
        RouterController.class.getAnnotation(ConditionalOnTeamsRole.class);
    assertThat(annotation).isNotNull();
    assertThat(annotation.value()).isEqualTo(TeamsRole.API);
  }

  @Test
  void listRouteDecisionsReturnsOkEnvelope() throws Exception {
    RouteDecisionDto dto =
        new RouteDecisionDto(
            "rd-1",
            "msg-1",
            "conv-1",
            "sess-1",
            "WAKE_AGENTS",
            "SLOW",
            List.of("agent-leader"),
            "LEADER_DEFAULT",
            "v1",
            "真人消息触发 Leader 默认响应",
            false,
            LocalDateTime.of(2026, 12, 12, 12, 0));
    when(routerFacade.listRouteDecisions("conv-1", 30)).thenReturn(List.of(dto));

    mockMvc
        .perform(get("/api/v1/conversations/conv-1/route-decisions").param("limit", "30"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data[0].id").value("rd-1"))
        .andExpect(jsonPath("$.data[0].ruleCode").value("LEADER_DEFAULT"))
        .andExpect(jsonPath("$.data[0].targetMemberIds[0]").value("agent-leader"));
  }
}
