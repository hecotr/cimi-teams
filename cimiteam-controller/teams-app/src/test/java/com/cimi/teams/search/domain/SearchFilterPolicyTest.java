package com.cimi.teams.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** {@link SearchFilterPolicy} 搜索过滤规则单元测试。 */
class SearchFilterPolicyTest {

  @Test
  void matchesMessageSkipsRecalledAndAppliesKeywordSenderAndTimeRange() {
    LocalDateTime t1 = LocalDateTime.of(2026, 12, 12, 10, 0);
    LocalDateTime t2 = LocalDateTime.of(2026, 12, 12, 11, 0);
    LocalDateTime t3 = LocalDateTime.of(2026, 12, 12, 12, 0);

    assertThat(
            SearchFilterPolicy.matchesMessage(
                "RECALLED", "接口方案", "m-1", t2, "接口", null, null, null))
        .isFalse();
    assertThat(
            SearchFilterPolicy.matchesMessage("NORMAL", "接口方案评审", "m-1", t2, "接口", "m-1", t1, t3))
        .isTrue();
    assertThat(
            SearchFilterPolicy.matchesMessage("NORMAL", "接口方案评审", "m-2", t2, "接口", "m-1", t1, t3))
        .isFalse();
    assertThat(
            SearchFilterPolicy.matchesMessage(
                "NORMAL", "接口方案评审", "m-1", t1.minusMinutes(1), "接口", "m-1", t1, t3))
        .isFalse();
  }

  @Test
  void matchesTaskFiltersByTitleDescriptionStatusPriorityAndAssignee() {
    assertThat(
            SearchFilterPolicy.matchesTask(
                "重构支付网关",
                "支持异步回调",
                "IN_PROGRESS",
                "HIGH",
                "m-dev",
                "回调",
                "in_progress",
                "high",
                "m-dev"))
        .isTrue();
    assertThat(
            SearchFilterPolicy.matchesTask(
                "重构支付网关", "支持异步回调", "DONE", "HIGH", "m-dev", "回调", "IN_PROGRESS", null, null))
        .isFalse();
  }

  @Test
  void validateTimeRangeRejectsInvertedBounds() {
    LocalDateTime start = LocalDateTime.of(2026, 12, 12, 12, 0);
    LocalDateTime end = LocalDateTime.of(2026, 12, 12, 11, 0);
    assertThatThrownBy(() -> SearchFilterPolicy.validateTimeRange(start, end))
        .isInstanceOf(BizException.class);
  }

  @Test
  void buildSnippetCentersAroundKeyword() {
    String text = "这是一段用于测试的长文本内容，其中包含关键的接口协议变更说明，后续还有更多补充信息用于校验摘要截断效果。";
    String snippet = SearchFilterPolicy.buildSnippet(text, "接口协议");
    assertThat(snippet).contains("接口协议");
  }
}
