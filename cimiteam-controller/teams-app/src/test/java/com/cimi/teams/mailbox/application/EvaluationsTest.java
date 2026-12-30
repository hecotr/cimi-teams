package com.cimi.teams.mailbox.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.mailbox.application.Evaluations.Definition;
import com.cimi.teams.mailbox.application.Evaluations.Rule;
import com.cimi.teams.platform.core.error.BizException;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvaluationsTest {
  @Test
  void trialDurationMustHaveOneValidUnit() {
    assertThat(new Evaluations.Change("START", 2, null, 1, 168, null).trialMinutes())
        .isEqualTo(10080);
    assertThat(new Evaluations.Change("START", 2, null, 1, null, 1).trialMinutes()).isEqualTo(1);
    assertThatThrownBy(() -> new Evaluations.Change("START", 2, null, 1, null, 0).trialMinutes())
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> new Evaluations.Change("START", 2, null, 1, 1, 1).trialMinutes())
        .isInstanceOf(BizException.class);
  }

  @Test
  void deterministicChecksDistinguishMissingTimingAndRejectedOutput() {
    var rule = new Rule("合计", "示例", 100L);
    rule.validate();
    assertThat(rule.check("合计 12", 100L)).isEqualTo("PASS");
    assertThat(rule.check("合计 12", 101L)).isEqualTo("SLOW");
    assertThat(rule.check("合计 12", null)).isEqualTo("UNKNOWN");
    assertThat(rule.check("示例合计 12", 20L)).isEqualTo("FORBIDDEN_TEXT");
    assertThat(rule.check("缺失", 20L)).isEqualTo("MISSING_TEXT");
  }

  @Test
  void duplicateSamplesAndIdenticalRulesAreInvalid() {
    var baseline = new Rule("合计", null, null);
    var candidate = new Rule("合计", "示例", null);
    assertThatThrownBy(
            () -> new Definition("复核", "依据", List.of("1", "1"), baseline, candidate).validate())
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () -> new Definition("复核", "依据", List.of("1"), baseline, baseline).validate())
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> new Rule("", "", 0L).validate()).isInstanceOf(BizException.class);
  }
}
