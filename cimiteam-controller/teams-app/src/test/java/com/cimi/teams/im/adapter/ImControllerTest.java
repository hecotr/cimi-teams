package com.cimi.teams.im.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.UnreadSummaryDto;
import com.cimi.teams.im.application.ImConversationService;
import com.cimi.teams.im.application.ImMessageService;
import com.cimi.teams.im.application.ImStreamService;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link ConversationController} 与 {@link MessageController} REST 接口单元测试。 */
class ImControllerTest {

  private ImConversationService conversationService;
  private ImMessageService messageService;
  private ImStreamService streamService;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    conversationService = mock(ImConversationService.class);
    messageService = mock(ImMessageService.class);
    streamService = mock(ImStreamService.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));

    ConversationController convController =
        new ConversationController(conversationService, currentUserResolver);
    MessageController msgController =
        new MessageController(
            messageService, conversationService, streamService, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(convController, msgController)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void controllersAreGatedByApiTeamsRole() {
    ConditionalOnTeamsRole convRole =
        ConversationController.class.getAnnotation(ConditionalOnTeamsRole.class);
    ConditionalOnTeamsRole msgRole =
        MessageController.class.getAnnotation(ConditionalOnTeamsRole.class);
    assertThat(convRole).isNotNull();
    assertThat(convRole.value()).isEqualTo(TeamsRole.API);
    assertThat(msgRole).isNotNull();
    assertThat(msgRole.value()).isEqualTo(TeamsRole.API);
  }

  @Test
  void conversationAndUnreadEndpointsReturnExpectedEnvelope() throws Exception {
    ConversationDto dto =
        new ConversationDto(
            "c1",
            "t1",
            "ts1",
            "TEAM_CHANNEL",
            "前端联调",
            null,
            false,
            "ACTIVE",
            "MENTION_ONLY",
            true,
            "ALL",
            12L,
            null,
            null,
            null,
            null,
            1,
            3,
            false,
            1,
            false);
    when(conversationService.listMyConversations("u1", "t1", null, null)).thenReturn(List.of(dto));
    when(conversationService.getUnreadSummary("u1"))
        .thenReturn(new UnreadSummaryDto(99, true, 5, false));
    when(conversationService.updateResponseMode("c1", "HUMAN_DISCUSSION", false, 1, "u1"))
        .thenReturn(dto);
    when(conversationService.markRead("c1", "u1", 12L, null)).thenReturn(12L);

    mockMvc
        .perform(get("/api/v1/conversations").param("teamId", "t1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("c1"));

    mockMvc
        .perform(get("/api/v1/conversations/unread-summary"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalUnread").value(99))
        .andExpect(jsonPath("$.data.totalOverflow").value(true));

    mockMvc
        .perform(
            patch("/api/v1/conversations/c1/response-mode")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"responseMode\":\"HUMAN_DISCUSSION\",\"agentsCanRead\":false,\"expectedVersion\":1}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("c1"));

    mockMvc
        .perform(
            post("/api/v1/conversations/c1:read")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"seq\":12}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.lastReadSeq").value(12));
  }

  @Test
  void messageSendAndHistoryEndpointsReturnExpectedEnvelope() throws Exception {
    MessageDto msg =
        new MessageDto(
            "msg1",
            "c1",
            10L,
            "m1",
            "HUMAN",
            "TEXT",
            "NORMAL",
            "CONVERSATION",
            true,
            Map.of("text", "hello"),
            "hello",
            null,
            Map.of(),
            "USER",
            "u1",
            0,
            null,
            null,
            null,
            false,
            "NORMAL",
            null,
            null,
            List.of(),
            null);
    when(messageService.sendHumanMessage(
            eq("c1"),
            eq("u1"),
            eq("cli-1"),
            eq("TEXT"),
            eq("NORMAL"),
            any(),
            any(),
            isNull(),
            isNull()))
        .thenReturn(msg);
    when(messageService.listMessages("c1", "u1", 5L, null, 50))
        .thenReturn(new MessagePageDto(List.of(msg), 10L, false, 10L));

    mockMvc
        .perform(
            post("/api/v1/conversations/c1/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"clientMsgId\":\"cli-1\",\"type\":\"TEXT\",\"interactionMode\":\"NORMAL\",\"content\":{\"text\":\"hello\"}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.seq").value(10));

    mockMvc
        .perform(
            get("/api/v1/conversations/c1/messages").param("afterSeq", "5").param("limit", "50"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.nextSeq").value(10))
        .andExpect(jsonPath("$.data.items[0].id").value("msg1"));
  }
}
