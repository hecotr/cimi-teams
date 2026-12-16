package com.cimi.teams.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** {@link NotificationUnreadPolicy} 及通知领域枚举的单元测试。 */
class NotificationUnreadPolicyTest {

  @Test
  void unreadCountWithinCapDoesNotOverflow() {
    assertThat(NotificationUnreadPolicy.capDisplayCount(0L)).isZero();
    assertThat(NotificationUnreadPolicy.isOverflow(0L)).isFalse();
    assertThat(NotificationUnreadPolicy.formatBadgeText(0L)).isEqualTo("0");

    assertThat(NotificationUnreadPolicy.capDisplayCount(42L)).isEqualTo(42);
    assertThat(NotificationUnreadPolicy.isOverflow(42L)).isFalse();
    assertThat(NotificationUnreadPolicy.formatBadgeText(42L)).isEqualTo("42");

    assertThat(NotificationUnreadPolicy.capDisplayCount(99L)).isEqualTo(99);
    assertThat(NotificationUnreadPolicy.isOverflow(99L)).isFalse();
    assertThat(NotificationUnreadPolicy.formatBadgeText(99L)).isEqualTo("99");
  }

  @Test
  void unreadCountAboveCapReturns99AndOverflow() {
    assertThat(NotificationUnreadPolicy.capDisplayCount(100L)).isEqualTo(99);
    assertThat(NotificationUnreadPolicy.isOverflow(100L)).isTrue();
    assertThat(NotificationUnreadPolicy.formatBadgeText(100L)).isEqualTo("99+");

    assertThat(NotificationUnreadPolicy.capDisplayCount(999L)).isEqualTo(99);
    assertThat(NotificationUnreadPolicy.isOverflow(999L)).isTrue();
    assertThat(NotificationUnreadPolicy.formatBadgeText(999L)).isEqualTo("99+");
  }

  @Test
  void negativeUnreadCountClampsToZero() {
    assertThat(NotificationUnreadPolicy.capDisplayCount(-5L)).isZero();
    assertThat(NotificationUnreadPolicy.isOverflow(-5L)).isFalse();
    assertThat(NotificationUnreadPolicy.formatBadgeText(-5L)).isEqualTo("0");
  }

  @Test
  void validateTitleRejectsBlankAndOversized() {
    assertThat(NotificationUnreadPolicy.validateTitle("  新待办提醒  ")).isEqualTo("新待办提醒");

    assertThatThrownBy(() -> NotificationUnreadPolicy.validateTitle(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> NotificationUnreadPolicy.validateTitle("   "))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    String tooLongTitle = "a".repeat(NotificationUnreadPolicy.MAX_TITLE_LENGTH + 1);
    assertThatThrownBy(() -> NotificationUnreadPolicy.validateTitle(tooLongTitle))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void validateBodyRejectsBlankAndOversized() {
    assertThat(NotificationUnreadPolicy.validateBody("  请审批任务 #12  ")).isEqualTo("请审批任务 #12");

    assertThatThrownBy(() -> NotificationUnreadPolicy.validateBody(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> NotificationUnreadPolicy.validateBody("\t\n"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    String tooLongBody = "b".repeat(NotificationUnreadPolicy.MAX_BODY_LENGTH + 1);
    assertThatThrownBy(() -> NotificationUnreadPolicy.validateBody(tooLongBody))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void normalizeLimitHandlesDefaultsAndBounds() {
    assertThat(NotificationUnreadPolicy.normalizeLimit(null))
        .isEqualTo(NotificationUnreadPolicy.DEFAULT_PAGE_LIMIT);
    assertThat(NotificationUnreadPolicy.normalizeLimit(15)).isEqualTo(15);
    assertThat(NotificationUnreadPolicy.normalizeLimit(200))
        .isEqualTo(NotificationUnreadPolicy.MAX_PAGE_LIMIT);

    assertThatThrownBy(() -> NotificationUnreadPolicy.normalizeLimit(0))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> NotificationUnreadPolicy.normalizeLimit(-1))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void cursorRoundTripAndInvalidCursorRejection() {
    LocalDateTime ts = LocalDateTime.of(2026, 12, 12, 14, 30, 15, 123_000_000);
    String encoded = NotificationUnreadPolicy.encodeCursor(ts, "notif001");
    NotificationUnreadPolicy.CursorToken decoded = NotificationUnreadPolicy.decodeCursor(encoded);

    assertThat(decoded.createTime()).isEqualTo(ts);
    assertThat(decoded.id()).isEqualTo("notif001");

    assertThatThrownBy(() -> NotificationUnreadPolicy.decodeCursor("!!!invalid-cursor!!!"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void categoryAndPriorityParsing() {
    assertThat(NotificationCategory.parse("todo")).isEqualTo(NotificationCategory.TODO);
    assertThat(NotificationCategory.parse("MENTION")).isEqualTo(NotificationCategory.MENTION);
    assertThat(NotificationCategory.parse("TASK")).isEqualTo(NotificationCategory.TASK);
    assertThat(NotificationCategory.parse("APPROVAL")).isEqualTo(NotificationCategory.APPROVAL);
    assertThat(NotificationCategory.parse("SYSTEM")).isEqualTo(NotificationCategory.SYSTEM);

    assertThatThrownBy(() -> NotificationCategory.parse("UNKNOWN"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThat(NotificationPriority.parseOrDefault(null)).isEqualTo(NotificationPriority.NORMAL);
    assertThat(NotificationPriority.parseOrDefault("  ")).isEqualTo(NotificationPriority.NORMAL);
    assertThat(NotificationPriority.parseOrDefault("high")).isEqualTo(NotificationPriority.HIGH);
    assertThat(NotificationPriority.parseOrDefault("URGENT"))
        .isEqualTo(NotificationPriority.URGENT);

    assertThatThrownBy(() -> NotificationPriority.parseOrDefault("CRITICAL"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
