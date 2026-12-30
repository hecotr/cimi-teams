package com.cimi.teams.definition.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;

class TeamDesignsTest {
  private final ProjectFacade projects = mock(ProjectFacade.class);
  private final TeamTemplates teams = mock(TeamTemplates.class);
  private final ChatModel model = mock(ChatModel.class);
  private final TeamDesigns designs = new TeamDesigns(projects, teams, Optional.of(model));
  private static final String ROLE = "{\"name\":\"审核\",\"responsibility\":\"核对交付物\"}";
  private static final String VALID = "{\"agents\":[" + ROLE + "],\"stages\":[\"评审\"]}";

  private TeamDesigns.Design generate(String response) {
    when(projects.hasProjectAdminRole("project", "actor")).thenReturn(true);
    when(model.call(any(Message[].class))).thenReturn(response);
    return designs.generate("project", new TeamDesigns.Request("审核交付物"), "actor");
  }

  @Test
  void previewDoesNotCreateOrPublish() {
    assertThat(generate(VALID).stages()).containsExactly("评审");
    verifyNoInteractions(teams);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        VALID + " {}",
        "{\"agents\":[" + ROLE + "],\"stages\":[],\"grants\":[\"admin\"]}",
        "{\"agents\":[" + ROLE + "," + ROLE + "],\"stages\":[]}",
        "{\"agents\":[" + ROLE + "],\"stages\":[\"审核\",\" 审核\"]}",
        "null",
        "bad"
      })
  void rejectsMalformedOrPrivilegedModelOutput(String response) {
    assertThatThrownBy(() -> generate(response)).isInstanceOf(BizException.class);
    verifyNoInteractions(teams);
  }
}
