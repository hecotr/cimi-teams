package com.cimi.teams.definition.adapter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.definition.api.TaskDefaults;
import com.cimi.teams.definition.application.WorkflowDrafts;
import com.cimi.teams.definition.application.WorkflowPublisher;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class WorkflowControllerTest {
  @Test
  void draftRoutesUseAuthenticatedUserAndRevision() throws Exception {
    var users = mock(CurrentUserResolver.class);
    when(users.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("owner", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    var drafts = mock(WorkflowDrafts.class);
    var publisher = mock(WorkflowPublisher.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(new WorkflowController(publisher, drafts, users)).build();
    String base = "/api/v1/teams/team/collab-definition/versions";
    var input =
        new WorkflowPublisher.Publish(
            "Demo",
            2,
            null,
            List.of(),
            "DIRECT",
            List.of(),
            Map.of("claimTask", List.of("LEADER")),
            new TaskDefaults("报告", "MANUAL"));
    when(drafts.save("team", "r1", input, "owner"))
        .thenReturn(new WorkflowDrafts.Draft("r2", input));
    mvc.perform(
            put(base + "/draft")
                .param("revision", "r1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
        {"name":"Demo","expectedVersion":2,"mode":"DIRECT","stages":[],
        "autonomyPolicy":{"claimTask":["LEADER"]},"taskDefaults":{"completionCriteria":"报告","acceptanceMode":"MANUAL"}}
        """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.revision").value("r2"))
        .andExpect(jsonPath("$.data.input.taskDefaults.acceptanceMode").value("MANUAL"));
    mvc.perform(post(base + "/v1/copy")).andExpect(status().isOk());
    verify(drafts).copy("team", "v1", "owner");
    mvc.perform(post(base + "/draft/publish").param("revision", "r2")).andExpect(status().isOk());
    verify(drafts).publish("team", "r2", "owner");
    mvc.perform(delete(base + "/draft").param("revision", "r3")).andExpect(status().isOk());
    verify(drafts).delete("team", "r3", "owner");
  }
}
