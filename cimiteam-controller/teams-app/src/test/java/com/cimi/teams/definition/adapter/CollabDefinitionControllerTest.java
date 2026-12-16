package com.cimi.teams.definition.adapter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.definition.api.RoutingPolicyDto;
import com.cimi.teams.definition.domain.BuiltinDefaultDefinition;
import com.cimi.teams.definition.domain.CollabMode;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link CollabDefinitionController} 只读 REST 接口单元测试。 */
class CollabDefinitionControllerTest {

  private DefinitionFacade definitionFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    definitionFacade = mock(DefinitionFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    CollabDefinitionController controller =
        new CollabDefinitionController(definitionFacade, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void getDefaultCollabDefinitionReturnsOkEnvelope() throws Exception {
    when(definitionFacade.getBuiltinDefaultDefinition()).thenReturn(sampleDto());

    mockMvc
        .perform(get("/api/v1/collab-definitions/default"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(
            jsonPath("$.data.definitionId").value(BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID))
        .andExpect(jsonPath("$.data.mode").value(CollabMode.LEADER_CENTRALIZED.name()))
        .andExpect(jsonPath("$.data.guardPolicy.maxChainDepth").value(6))
        .andExpect(jsonPath("$.data.guardPolicy.maxPingPongTurns").value(4))
        .andExpect(jsonPath("$.data.guardPolicy.maxConcurrentTurnsPerTeam").value(4))
        .andExpect(jsonPath("$.data.guardPolicy.debounceWindowMs").value(2000))
        .andExpect(jsonPath("$.data.routingPolicy.explicitMentionEnabled").value(true));
  }

  @Test
  void getTeamCollabDefinitionReturnsEffectiveDefinition() throws Exception {
    when(definitionFacade.getEffectiveDefinitionForTeam("team-1")).thenReturn(sampleDto());

    mockMvc
        .perform(get("/api/v1/teams/team-1/collab-definition"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.versionId").value(BuiltinDefaultDefinition.DEFAULT_VERSION_ID))
        .andExpect(jsonPath("$.data.builtin").value(true));
  }

  private static CollabDefinitionDto sampleDto() {
    return new CollabDefinitionDto(
        BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID,
        BuiltinDefaultDefinition.DEFAULT_VERSION_ID,
        1,
        BuiltinDefaultDefinition.DEFAULT_NAME,
        BuiltinDefaultDefinition.DEFAULT_DESCRIPTION,
        true,
        "ACTIVE",
        CollabMode.LEADER_CENTRALIZED.name(),
        BuiltinDefaultDefinition.DEFAULT_INSTRUCTIONS,
        new GuardPolicyDto(6, 4, 600, 4, 2000L),
        new RoutingPolicyDto(true, true, true));
  }
}
