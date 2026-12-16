package com.cimi.teams.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.audit.api.AuditLogDto;
import com.cimi.teams.audit.api.AuditQuery;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.audit.infrastructure.AuditLogEntity;
import com.cimi.teams.audit.infrastructure.AuditLogMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link AuditApplicationService} 单元测试。 */
class AuditApplicationServiceTest {

  private AuditLogMapper auditLogMapper;
  private AuditApplicationService service;

  @BeforeEach
  void setUp() {
    auditLogMapper = mock(AuditLogMapper.class);
    service = new AuditApplicationService(auditLogMapper);
  }

  @Test
  void recordPersistsValidatedAuditEntity() {
    when(auditLogMapper.insert(any(AuditLogEntity.class))).thenReturn(1);

    RecordAuditCommand command =
        new RecordAuditCommand(
            "u1",
            "user",
            "Alice",
            "team.member.remove",
            "TEAM_MEMBER",
            "tm-2",
            "team-1",
            "移除非活跃成员 tm-2",
            "10.0.0.8",
            "web",
            "trace-9",
            "success");

    AuditLogDto dto = service.record(command);

    assertThat(dto.id()).isNotBlank();
    assertThat(dto.actorType()).isEqualTo("USER");
    assertThat(dto.source()).isEqualTo("WEB");
    assertThat(dto.result()).isEqualTo("SUCCESS");
    assertThat(dto.action()).isEqualTo("team.member.remove");

    ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
    verify(auditLogMapper).insert(captor.capture());
    assertThat(captor.getValue().getResourceType()).isEqualTo("TEAM_MEMBER");
    assertThat(captor.getValue().getResult()).isEqualTo("SUCCESS");
  }

  @Test
  void listAuditLogsSupportsNullAndFilteredQueries() {
    AuditLogEntity row = new AuditLogEntity();
    row.setId("aud-1");
    row.setActorId("u1");
    row.setActorType("USER");
    row.setActorName("Alice");
    row.setAction("todo.decide");
    row.setResourceType("TODO");
    row.setResourceId("todo-1");
    row.setTeamId("team-1");
    row.setSource("WEB");
    row.setResult("SUCCESS");
    row.setCreateTime(LocalDateTime.of(2026, 12, 12, 13, 0, 0));
    when(auditLogMapper.selectList(any())).thenReturn(List.of(row));

    List<AuditLogDto> all = service.listAuditLogs(null);
    assertThat(all).hasSize(1);
    assertThat(all.get(0).id()).isEqualTo("aud-1");

    AuditQuery query =
        new AuditQuery(
            "u1",
            "TODO",
            "todo-1",
            "todo.decide",
            "team-1",
            "success",
            LocalDateTime.of(2026, 12, 12, 0, 0, 0),
            LocalDateTime.of(2026, 12, 12, 23, 59, 59),
            20);
    List<AuditLogDto> filtered = service.listAuditLogs(query);
    assertThat(filtered).hasSize(1);
    assertThat(filtered.get(0).action()).isEqualTo("todo.decide");
  }

  @Test
  void recordRejectsNullCommandAndInvalidQueryTimeRange() {
    assertThatThrownBy(() -> service.record(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    AuditQuery invalidRange =
        new AuditQuery(
            null,
            null,
            null,
            null,
            null,
            null,
            LocalDateTime.of(2026, 12, 12, 15, 0, 0),
            LocalDateTime.of(2026, 12, 12, 14, 0, 0),
            10);
    assertThatThrownBy(() -> service.listAuditLogs(invalidRange))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
