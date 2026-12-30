package com.cimi.teams.audit.adapter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.AuditLogDto;
import com.cimi.teams.audit.api.AuditQuery;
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

/** {@link AuditController} REST 接口单元测试。 */
class AuditControllerTest {

  private AuditFacade auditFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    auditFacade = mock(AuditFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(
            new TeamsPrincipal("u1", "auditor", "Auditor", ActorType.HUMAN, Set.of("AUDITOR")));
    AuditController controller = new AuditController(auditFacade, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void listAuditLogsReturnsEnvelope() throws Exception {
    AuditLogDto dto =
        new AuditLogDto(
            "aud-1",
            "u1",
            "USER",
            "Alice",
            "lease.force_release",
            "LEASE",
            "lease-1",
            "team-1",
            "强制释放卡死租约",
            "10.0.0.8",
            "WEB",
            "trace-1",
            "SUCCESS",
            LocalDateTime.of(2026, 12, 12, 13, 10, 0));
    when(auditFacade.listAuditLogs(any(AuditQuery.class))).thenReturn(List.of(dto));

    mockMvc
        .perform(
            get("/api/v1/admin/audit-logs")
                .param("actorId", "u1")
                .param("action", "lease.force_release")
                .param("result", "SUCCESS")
                .param("limit", "20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data[0].id").value("aud-1"))
        .andExpect(jsonPath("$.data[0].action").value("lease.force_release"))
        .andExpect(jsonPath("$.data[0].result").value("SUCCESS"));
  }

  @Test
  void ordinaryUserCannotReadAuditRecords() throws Exception {
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u2", "member", "Member", ActorType.HUMAN, Set.of("USER")));
    mockMvc.perform(get("/api/v1/admin/audit-logs")).andExpect(status().isForbidden());
    org.mockito.Mockito.verifyNoInteractions(auditFacade);
  }
}
