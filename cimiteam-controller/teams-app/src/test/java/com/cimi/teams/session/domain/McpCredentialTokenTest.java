package com.cimi.teams.session.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** {@link McpCredentialToken} 及会话状态枚举纯领域单元测试。 */
class McpCredentialTokenTest {

  @Test
  void generateRawTokenProducesUniqueHighEntropyTokensWithPrefix() {
    Set<String> tokens = new HashSet<>();
    for (int i = 0; i < 64; i++) {
      String token = McpCredentialToken.generateRawToken();
      assertThat(token).startsWith(McpCredentialToken.TOKEN_PREFIX);
      assertThat(token.length()).isGreaterThanOrEqualTo(50);
      tokens.add(token);
    }
    assertThat(tokens).hasSize(64);
  }

  @Test
  void sha256HexIsDeterministicAnd64LowercaseHexChars() {
    String raw = "cimi_mcp_test_token_value";
    String hash1 = McpCredentialToken.sha256Hex(raw);
    String hash2 = McpCredentialToken.sha256Hex(raw);

    assertThat(hash1).isEqualTo(hash2);
    assertThat(hash1).matches("^[0-9a-f]{64}$");
    assertThat(McpCredentialToken.constantTimeEqualsHash(hash1, hash2)).isTrue();
    assertThat(
            McpCredentialToken.constantTimeEqualsHash(hash1, McpCredentialToken.sha256Hex("other")))
        .isFalse();
    assertThat(McpCredentialToken.constantTimeEqualsHash(hash1, null)).isFalse();
  }

  @Test
  void sha256HexRejectsNullOrBlankToken() {
    assertThatThrownBy(() -> McpCredentialToken.sha256Hex(null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> McpCredentialToken.sha256Hex("   "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void resolveTtlAppliesDefaultAndEnforcesBounds() {
    assertThat(McpCredentialToken.resolveTtl(null)).isEqualTo(McpCredentialToken.DEFAULT_TTL);
    assertThat(McpCredentialToken.resolveTtl(Duration.ofMinutes(15)))
        .isEqualTo(Duration.ofMinutes(15));
    assertThat(McpCredentialToken.resolveTtl(McpCredentialToken.MAX_TTL))
        .isEqualTo(McpCredentialToken.MAX_TTL);

    assertThatThrownBy(() -> McpCredentialToken.resolveTtl(Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> McpCredentialToken.resolveTtl(Duration.ofSeconds(-5)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> McpCredentialToken.resolveTtl(Duration.ofHours(25)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void expirationAndRevocationChecksBehaveAccurately() {
    LocalDateTime issuedAt = LocalDateTime.of(2026, 12, 12, 10, 0, 0);
    LocalDateTime expiresAt = issuedAt.plusMinutes(30);

    assertThat(McpCredentialToken.isExpired(expiresAt, issuedAt, issuedAt.plusMinutes(29)))
        .isFalse();
    assertThat(McpCredentialToken.isExpired(expiresAt, issuedAt, expiresAt)).isTrue();
    assertThat(McpCredentialToken.isExpired(expiresAt, issuedAt, expiresAt.plusSeconds(1)))
        .isTrue();

    // 当 expiresAt 为空时，按 issuedAt + DEFAULT_TTL 回落判定
    assertThat(McpCredentialToken.isExpired(null, issuedAt, issuedAt.plusMinutes(10))).isFalse();
    assertThat(
            McpCredentialToken.isExpired(
                null, issuedAt, issuedAt.plus(McpCredentialToken.DEFAULT_TTL)))
        .isTrue();

    assertThat(McpCredentialToken.isRevoked(null)).isFalse();
    assertThat(McpCredentialToken.isRevoked(issuedAt.plusMinutes(1))).isTrue();
  }

  @Test
  void workerIdBindingCheckEnforcesExactMatch() {
    assertThat(McpCredentialToken.isWorkerBound("worker-a", "worker-a")).isTrue();
    assertThat(McpCredentialToken.isWorkerBound("worker-a", "worker-b")).isFalse();
    assertThat(McpCredentialToken.isWorkerBound(null, "worker-a")).isFalse();
    assertThat(McpCredentialToken.isWorkerBound("worker-a", null)).isFalse();
    assertThat(McpCredentialToken.isWorkerBound("  ", "  ")).isFalse();
  }

  @Test
  void consumedSeqAdvancementRuleIsStrictlyMonotonic() {
    assertThat(McpCredentialToken.canAdvanceConsumedSeq(0L, 1L)).isTrue();
    assertThat(McpCredentialToken.canAdvanceConsumedSeq(10L, 25L)).isTrue();
    assertThat(McpCredentialToken.canAdvanceConsumedSeq(10L, 10L)).isFalse();
    assertThat(McpCredentialToken.canAdvanceConsumedSeq(10L, 5L)).isFalse();
    assertThat(McpCredentialToken.canAdvanceConsumedSeq(0L, -1L)).isFalse();
  }

  @Test
  void statusAndKindEnumsParseValidValuesAndRejectUnknown() {
    assertThat(TeamSessionStatus.fromCode("ACTIVE")).isEqualTo(TeamSessionStatus.ACTIVE);
    assertThat(TeamSessionStatus.fromCode("paused")).isEqualTo(TeamSessionStatus.PAUSED);
    assertThat(TeamSessionStatus.fromCode("COMPLETED")).isEqualTo(TeamSessionStatus.COMPLETED);
    assertThat(TeamSessionStatus.fromCode("CANCELLED")).isEqualTo(TeamSessionStatus.CANCELLED);
    assertThat(TeamSessionStatus.fromCode("ARCHIVED")).isEqualTo(TeamSessionStatus.ARCHIVED);
    assertThat(TeamSessionStatus.ACTIVE.isActive()).isTrue();
    assertThat(TeamSessionStatus.ARCHIVED.isActive()).isFalse();

    assertThat(MemberSessionStatus.fromCode("ACTIVE")).isEqualTo(MemberSessionStatus.ACTIVE);
    assertThat(MemberSessionStatus.fromCode("PAUSED")).isEqualTo(MemberSessionStatus.PAUSED);
    assertThat(MemberSessionStatus.fromCode("CLOSED")).isEqualTo(MemberSessionStatus.CLOSED);
    assertThat(MemberSessionStatus.ACTIVE.canAcceptMcpCall()).isTrue();
    assertThat(MemberSessionStatus.PAUSED.canAcceptMcpCall()).isFalse();
    assertThat(MemberSessionStatus.CLOSED.canAcceptMcpCall()).isFalse();

    assertThat(TeamSessionKind.fromCode("DISCUSSION")).isEqualTo(TeamSessionKind.DISCUSSION);
    assertThat(TeamSessionKind.fromCode("TASK")).isEqualTo(TeamSessionKind.TASK);

    assertThatThrownBy(() -> TeamSessionStatus.fromCode("UNKNOWN"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MemberSessionStatus.fromCode("UNKNOWN"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> TeamSessionKind.fromCode("UNKNOWN"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
