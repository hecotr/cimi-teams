package com.cimi.teams.context.adapter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.context.api.ContextFacade;
import com.cimi.teams.context.api.ContextItemDto;
import com.cimi.teams.context.api.ContextSummaryDto;
import com.cimi.teams.context.api.ConversationContextDto;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link ContextController} REST 接口单元测试。 */
class ContextControllerTest {

  private ContextFacade contextFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    contextFacade = mock(ContextFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    ContextController controller = new ContextController(contextFacade, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void getConversationContextReturnsSummaryAndItems() throws Exception {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0, 0);
    ContextSummaryDto summary =
        new ContextSummaryDto("sum-1", "conv-1", 1L, 15L, "核心共识摘要", "gpt-4o", false, now, now);
    ContextItemDto item =
        new ContextItemDto(
            "item-1",
            "CONVERSATION",
            "conv-1",
            "FACT",
            "接口规范",
            "统一 ApiResponse",
            null,
            null,
            1,
            now,
            now);
    when(contextFacade.getConversationContext("conv-1"))
        .thenReturn(new ConversationContextDto("conv-1", summary, List.of(item)));

    mockMvc
        .perform(get("/api/v1/conversations/conv-1/context"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.conversationId").value("conv-1"))
        .andExpect(jsonPath("$.data.latestSummary.id").value("sum-1"))
        .andExpect(jsonPath("$.data.latestSummary.toSeq").value(15))
        .andExpect(jsonPath("$.data.items[0].id").value("item-1"))
        .andExpect(jsonPath("$.data.items[0].itemType").value("FACT"));
  }
}
