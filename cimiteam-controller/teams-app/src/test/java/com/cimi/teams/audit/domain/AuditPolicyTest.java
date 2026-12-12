package com.cimi.teams.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** {@link AuditPolicy}、{@link AuditActorType}、{@link AuditSource} 与 {@link AuditResult} 单元测试。 */
class AuditPolicyTest {

  @Test
  void parseEnumsIgnoresCaseAndRejectsUnknownValues() {
    assertThat(AuditActorType.parse(" user ")).isEqualTo(AuditActorType.USER);
    assertThat(AuditSource.parse("mcp")).isEqualTo(AuditSource.MCP);
    assertThat(AuditResult.parse("denied")).isEqualTo(AuditResult.DENIED);

    assertThatThrownBy(() -> AuditActorType.parse("ROBOT"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> AuditSource.parse("CLI"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> AuditResult.parse("PENDING"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void validateTimeRangeAndLimitBounds() {
    LocalDateTime t1 = LocalDateTime.of(2026, 12, 12, 10, 0, 0);
    LocalDateTime t2 = LocalDateTime.of(2026, 12, 12, 11, 0, 0);
    AuditPolicy.validateTimeRange(t1, t2);
    AuditPolicy.validateTimeRange(t1, t1);

    assertThatThrownBy(() -> AuditPolicy.validateTimeRange(t2, t1))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThat(AuditPolicy.normalizeLimit(null)).isEqualTo(50);
    assertThat(AuditPolicy.normalizeLimit(-1)).isEqualTo(50);
    assertThat(AuditPolicy.normalizeLimit(300)).isEqualTo(200);
    assertThat(AuditPolicy.normalizeLimit(30)).isEqualTo(30);
  }
}
