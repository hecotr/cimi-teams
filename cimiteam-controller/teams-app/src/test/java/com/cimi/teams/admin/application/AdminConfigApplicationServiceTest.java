package com.cimi.teams.admin.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.admin.api.SysConfigDto;
import com.cimi.teams.admin.api.UpsertSysConfigCommand;
import com.cimi.teams.admin.infrastructure.SysConfigEntity;
import com.cimi.teams.admin.infrastructure.SysConfigMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link AdminConfigApplicationService} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class AdminConfigApplicationServiceTest {

  @Mock private SysConfigMapper sysConfigMapper;

  private AdminConfigApplicationService service;

  @BeforeEach
  void setUp() {
    service = new AdminConfigApplicationService(sysConfigMapper);
  }

  @Test
  void getIntConfigParsesStoredValueAndFallsBackWhenMissing() {
    SysConfigEntity entity = new SysConfigEntity();
    entity.setKey("mailbox.wake_scan.interval_ms");
    entity.setValue("1000");
    when(sysConfigMapper.selectOne(any())).thenReturn(entity).thenReturn(null);

    assertThat(service.getIntConfig("mailbox.wake_scan.interval_ms", 500)).isEqualTo(1000);
    assertThat(service.getIntConfig("missing.key", 250)).isEqualTo(250);
  }

  @Test
  void upsertConfigInsertsWhenAbsent() {
    when(sysConfigMapper.selectOne(any())).thenReturn(null);
    when(sysConfigMapper.insert(any(SysConfigEntity.class))).thenReturn(1);

    SysConfigDto result =
        service.upsertConfig(
            new UpsertSysConfigCommand(
                "worker.alive.interval_seconds", "10", "心跳间隔", null, "user-admin-1"));

    assertThat(result.key()).isEqualTo("worker.alive.interval_seconds");
    assertThat(result.value()).isEqualTo("10");
    assertThat(result.version()).isEqualTo(0);
    verify(sysConfigMapper).insert(any(SysConfigEntity.class));
  }

  @Test
  void upsertConfigUpdatesWhenVersionMatchesAndRejectsMismatch() {
    SysConfigEntity existing = new SysConfigEntity();
    existing.setId("cfg-1");
    existing.setKey("guard.default.max_chain_depth");
    existing.setValue("6");
    existing.setVersion(2);
    when(sysConfigMapper.selectOne(any())).thenReturn(existing);

    assertThatThrownBy(
            () ->
                service.upsertConfig(
                    new UpsertSysConfigCommand(
                        "guard.default.max_chain_depth", "8", "更新深度", 1, "user-admin-1")))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4090);

    when(sysConfigMapper.updateById(any(SysConfigEntity.class))).thenReturn(1);
    when(sysConfigMapper.selectById("cfg-1")).thenReturn(existing);

    SysConfigDto updated =
        service.upsertConfig(
            new UpsertSysConfigCommand(
                "guard.default.max_chain_depth", "8", "更新深度", 2, "user-admin-1"));
    assertThat(updated.value()).isEqualTo("8");
  }

  @Test
  void listConfigsReturnsMappedItems() {
    SysConfigEntity e1 = new SysConfigEntity();
    e1.setId("1");
    e1.setKey("guard.default.max_chain_depth");
    e1.setValue("6");
    when(sysConfigMapper.selectList(any())).thenReturn(List.of(e1));

    List<SysConfigDto> list = service.listConfigs("guard.");
    assertThat(list).hasSize(1);
    assertThat(list.get(0).key()).isEqualTo("guard.default.max_chain_depth");
  }
}
