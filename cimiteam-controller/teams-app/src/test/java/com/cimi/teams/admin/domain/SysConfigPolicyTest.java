package com.cimi.teams.admin.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import org.junit.jupiter.api.Test;

/** {@link SysConfigPolicy} 领域校验与类型解析单元测试。 */
class SysConfigPolicyTest {

  @Test
  void validateKeyAcceptsStandardDottedAndUnderscoredKeys() {
    assertThat(SysConfigPolicy.validateKey("  mailbox.wake_scan.interval_ms  "))
        .isEqualTo("mailbox.wake_scan.interval_ms");
    assertThat(SysConfigPolicy.validateKey("guard.default.max-turns"))
        .isEqualTo("guard.default.max-turns");
  }

  @Test
  void validateKeyRejectsBlankOrIllegalCharacters() {
    assertThatThrownBy(() -> SysConfigPolicy.validateKey("  ")).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> SysConfigPolicy.validateKey("bad key!"))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> SysConfigPolicy.validateKey("a".repeat(129)))
        .isInstanceOf(BizException.class);
  }

  @Test
  void parseIntOrDefaultHandlesPlainQuotedAndInvalidValues() {
    assertThat(SysConfigPolicy.parseIntOrDefault("1000", 500)).isEqualTo(1000);
    assertThat(SysConfigPolicy.parseIntOrDefault("\"10\"", 5)).isEqualTo(10);
    assertThat(SysConfigPolicy.parseIntOrDefault("not-a-number", 42)).isEqualTo(42);
    assertThat(SysConfigPolicy.parseIntOrDefault(null, 42)).isEqualTo(42);
    assertThat(SysConfigPolicy.parseIntOrDefault("   ", 42)).isEqualTo(42);
  }
}
