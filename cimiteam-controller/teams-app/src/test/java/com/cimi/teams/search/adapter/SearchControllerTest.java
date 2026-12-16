package com.cimi.teams.search.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.search.api.MessageSearchResultDto;
import com.cimi.teams.search.api.SearchFacade;
import com.cimi.teams.search.api.TaskSearchResultDto;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link SearchController} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class SearchControllerTest {

  @Mock private SearchFacade searchFacade;
  @Mock private CurrentUserResolver currentUserResolver;

  private SearchController controller;

  @BeforeEach
  void setUp() {
    controller = new SearchController(searchFacade, currentUserResolver);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u-1", "alice", "爱丽丝", ActorType.HUMAN, Set.of("USER")));
  }

  @Test
  void searchEndpointsDelegateToFacade() {
    when(searchFacade.searchConversationMessages("u-1", "conv-1", "协议", null, null, null, null, 20))
        .thenReturn(new MessageSearchResultDto("conv-1", "协议", List.of(), 0, 10L, false));
    when(searchFacade.searchTeamTasks("u-1", "team-1", "任务", "TODO", null, null, 20))
        .thenReturn(new TaskSearchResultDto("team-1", "任务", List.of(), 0));

    ApiResponse<MessageSearchResultDto> msgResp =
        controller.searchConversationMessages("conv-1", "协议", null, null, null, null, 20);
    assertThat(msgResp.data().conversationId()).isEqualTo("conv-1");

    ApiResponse<TaskSearchResultDto> taskResp =
        controller.searchTeamTasks("team-1", "任务", "TODO", null, null, 20);
    assertThat(taskResp.data().teamId()).isEqualTo("team-1");
  }
}
