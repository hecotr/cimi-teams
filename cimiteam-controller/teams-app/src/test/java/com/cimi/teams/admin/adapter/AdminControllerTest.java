package com.cimi.teams.admin.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.cimi.teams.admin.api.AdminConfigFacade;
import com.cimi.teams.admin.api.SysConfigDto;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link AdminController} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class AdminControllerTest {

  @Mock private AdminConfigFacade adminConfigFacade;
  @Mock private CurrentUserResolver currentUserResolver;

  private AdminController controller;

  @BeforeEach
  void setUp() {
    controller = new AdminController(adminConfigFacade, currentUserResolver);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(
            new TeamsPrincipal("u-admin", "admin", "管理员", ActorType.HUMAN, Set.of("SUPER_ADMIN")));
  }

  @Test
  void listUpsertAndGetConfigEndpointsWork() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0);
    SysConfigDto dto =
        new SysConfigDto("cfg-1", "mailbox.wake_scan.interval_ms", "1000", "扫描间隔", 0, now, now);
    when(adminConfigFacade.listConfigs("mailbox.")).thenReturn(List.of(dto));
    when(adminConfigFacade.upsertConfig(any())).thenReturn(dto);
    when(adminConfigFacade.findConfigByKey("mailbox.wake_scan.interval_ms"))
        .thenReturn(Optional.of(dto));
    when(adminConfigFacade.findConfigByKey("unknown")).thenReturn(Optional.empty());

    ApiResponse<List<SysConfigDto>> listResp = controller.listConfigs("mailbox.");
    assertThat(listResp.data()).hasSize(1);

    ApiResponse<SysConfigDto> putResp =
        controller.upsertConfig(
            new UpsertSysConfigRequest("mailbox.wake_scan.interval_ms", "1000", "扫描间隔", 0));
    assertThat(putResp.data().key()).isEqualTo("mailbox.wake_scan.interval_ms");

    ApiResponse<SysConfigDto> getResp = controller.getConfig("mailbox.wake_scan.interval_ms");
    assertThat(getResp.data().value()).isEqualTo("1000");

    assertThatThrownBy(() -> controller.getConfig("unknown"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4040);
  }

  @Test
  void configurationRequiresSuperAdmin() {
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u", "member", "普通成员", ActorType.HUMAN, Set.of("USER")));
    assertThatThrownBy(() -> controller.listConfigs(null)).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> controller.getConfig("key")).isInstanceOf(BizException.class);
    assertThatThrownBy(
            () -> controller.upsertConfig(new UpsertSysConfigRequest("key", "1", "test", 0)))
        .isInstanceOf(BizException.class);
    org.mockito.Mockito.verifyNoInteractions(adminConfigFacade);
  }
}
