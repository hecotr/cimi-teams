package com.cimi.teams.iam.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** IAM 纯领域模型单元测试（覆盖 UserStatus、UserAccount、WsTicket）。 */
class IamDomainTest {

  @Test
  void userStatusShouldParseValidValuesAndRejectUnknown() {
    assertThat(UserStatus.fromCode("ACTIVE")).isEqualTo(UserStatus.ACTIVE);
    assertThat(UserStatus.fromCode("disabled")).isEqualTo(UserStatus.DISABLED);
    assertThat(UserStatus.ACTIVE.isActive()).isTrue();
    assertThat(UserStatus.DISABLED.isActive()).isFalse();

    assertThatThrownBy(() -> UserStatus.fromCode("UNKNOWN"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void userAccountShouldCreateSyncLoginAndDisableIdempotently() {
    LocalDateTime syncedAt = LocalDateTime.of(2027, 1, 10, 10, 0, 0);
    UserAccount account =
        UserAccount.createFromSso(
            "0123456789abcdef0123456789abcdef",
            "sso-sub-1001",
            "E1001",
            "张三",
            "zhangsan@example.com",
            "13800000001",
            "https://cdn.example.com/u1.png",
            "平台研发部",
            syncedAt);

    assertThat(account.getStatus()).isEqualTo(UserStatus.ACTIVE);
    assertThat(account.isActive()).isTrue();
    assertThat(account.getSyncedAt()).isEqualTo(syncedAt);

    LocalDateTime loginAt = syncedAt.plusMinutes(5);
    account.recordLogin(loginAt);
    assertThat(account.getLastLoginAt()).isEqualTo(loginAt);

    LocalDateTime updatedSyncAt = syncedAt.plusHours(1);
    account.syncProfile(
        "张三丰",
        "zsf@example.com",
        "13800000002",
        "https://cdn.example.com/u1-v2.png",
        "基础架构部",
        updatedSyncAt);
    assertThat(account.getDisplayName()).isEqualTo("张三丰");
    assertThat(account.getDepartment()).isEqualTo("基础架构部");
    assertThat(account.getSyncedAt()).isEqualTo(updatedSyncAt);

    LocalDateTime disabledAt = updatedSyncAt.plusMinutes(10);
    assertThat(account.disable(disabledAt)).isTrue();
    assertThat(account.getStatus()).isEqualTo(UserStatus.DISABLED);
    assertThat(account.getDisabledAt()).isEqualTo(disabledAt);
    // 幂等停用：再次停用返回 false 且不覆盖首次停用时间
    assertThat(account.disable(disabledAt.plusMinutes(5))).isFalse();
    assertThat(account.getDisabledAt()).isEqualTo(disabledAt);

    assertThatThrownBy(account::requireActive)
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.AUTH_4031);
    assertThatThrownBy(() -> account.recordLogin(disabledAt.plusMinutes(1)))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.AUTH_4031);
  }

  @Test
  void userAccountCreationShouldRejectMissingRequiredFields() {
    LocalDateTime now = LocalDateTime.of(2027, 1, 10, 10, 0, 0);
    assertThatThrownBy(
            () ->
                UserAccount.createFromSso(
                    "0123456789abcdef0123456789abcdef",
                    " ",
                    "E1001",
                    "张三",
                    null,
                    null,
                    null,
                    null,
                    now))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void wsTicketShouldEnforceDefaultTtlOneTimeConsumeAndExpiration() {
    Instant issuedAt = Instant.parse("2027-01-10T08:00:00Z");
    WsTicket ticket =
        WsTicket.issue("ticket-token-001", "0123456789abcdef0123456789abcdef", issuedAt);

    assertThat(ticket.getExpiresAt()).isEqualTo(issuedAt.plusSeconds(WsTicket.DEFAULT_TTL_SECONDS));
    assertThat(WsTicket.DEFAULT_TTL_SECONDS).isEqualTo(30L);
    assertThat(ticket.isExpired(issuedAt.plusSeconds(29))).isFalse();
    assertThat(ticket.isExpired(issuedAt.plusSeconds(30))).isTrue();
    assertThat(ticket.remainingTtlSeconds(issuedAt.plusSeconds(10))).isEqualTo(20L);

    WsTicket consumed = ticket.consume(issuedAt.plusSeconds(15));
    assertThat(consumed.isConsumed()).isTrue();

    // 一次性票据不能二次消费
    assertThatThrownBy(() -> consumed.consume(issuedAt.plusSeconds(16)))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.WS_4011);

    // 过期票据拒绝消费
    assertThatThrownBy(() -> ticket.consume(issuedAt.plusSeconds(30)))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.WS_4011);

    // 非法 TTL 拒绝签发
    assertThatThrownBy(
            () ->
                WsTicket.issue(
                    "ticket-token-002",
                    "0123456789abcdef0123456789abcdef",
                    issuedAt,
                    Duration.ZERO))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
