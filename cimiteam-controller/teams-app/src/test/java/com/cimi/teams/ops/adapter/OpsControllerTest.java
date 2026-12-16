package com.cimi.teams.ops.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.cimi.teams.ops.api.DeadLetterDto;
import com.cimi.teams.ops.api.OpsFacade;
import com.cimi.teams.ops.api.OpsHealthSummaryDto;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link OpsController} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class OpsControllerTest {

  @Mock private OpsFacade opsFacade;
  @Mock private CurrentUserResolver currentUserResolver;

  private OpsController controller;

  @BeforeEach
  void setUp() {
    controller = new OpsController(opsFacade, currentUserResolver);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(
            new TeamsPrincipal("u-ops", "ops", "运维人员", ActorType.HUMAN, Set.of("SUPER_ADMIN")));
  }

  @Test
  void opsEndpointsDelegateToFacade() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0);
    DeadLetterDto dto =
        new DeadLetterDto(
            "dlt-1",
            "router",
            "teams.im.events",
            0,
            10L,
            "k1",
            "e1",
            "{}",
            "err",
            2,
            "RESOLVED",
            "u-ops",
            now,
            now,
            now);
    when(opsFacade.listDeadLetters("NEW", null, 50)).thenReturn(List.of(dto));
    when(opsFacade.markDeadLetterResolved("dlt-1", "REPLAYED", "u-ops")).thenReturn(dto);
    when(opsFacade.getHealthSummary())
        .thenReturn(new OpsHealthSummaryDto("HEALTHY", 0L, 1L, 0L, 1L, now));

    ApiResponse<List<DeadLetterDto>> listResp = controller.listDeadLetters("NEW", null, 50);
    assertThat(listResp.data()).hasSize(1);

    ApiResponse<DeadLetterDto> resolveResp =
        controller.resolveDeadLetter("dlt-1", new ResolveDeadLetterRequest("REPLAYED"));
    assertThat(resolveResp.data().id()).isEqualTo("dlt-1");

    ApiResponse<OpsHealthSummaryDto> healthResp = controller.getHealthSummary();
    assertThat(healthResp.data().status()).isEqualTo("HEALTHY");
  }
}
