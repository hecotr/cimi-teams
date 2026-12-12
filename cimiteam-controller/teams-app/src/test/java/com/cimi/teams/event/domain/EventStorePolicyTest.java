package com.cimi.teams.event.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import org.junit.jupiter.api.Test;

/** {@link EventStorePolicy} 领域规则单元测试。 */
class EventStorePolicyTest {

  @Test
  void normalizeDefaultsAndBounds() {
    assertThat(EventStorePolicy.normalizeSchemaVersion(null)).isEqualTo(1);
    assertThat(EventStorePolicy.normalizeSchemaVersion(2)).isEqualTo(2);
    assertThat(EventStorePolicy.normalizePayload(null)).isEqualTo("{}");
    assertThat(EventStorePolicy.normalizePayload("  ")).isEqualTo("{}");
    assertThat(EventStorePolicy.normalizePayload(" {\"k\":1} ")).isEqualTo("{\"k\":1}");
    assertThat(EventStorePolicy.normalizeLimit(null)).isEqualTo(50);
    assertThat(EventStorePolicy.normalizeLimit(0)).isEqualTo(50);
    assertThat(EventStorePolicy.normalizeLimit(500)).isEqualTo(200);
    assertThat(EventStorePolicy.normalizeLimit(25)).isEqualTo(25);
  }

  @Test
  void rejectsInvalidRequiredFieldsAndSchemaVersion() {
    assertThatThrownBy(() -> EventStorePolicy.normalizeSchemaVersion(0))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> EventStorePolicy.validateType(" "))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> EventStorePolicy.validateAggregateType(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> EventStorePolicy.validateAggregateId(""))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
