package com.cimi.teams.mailbox.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.im.api.ParticipationMode;
import com.cimi.teams.platform.core.error.BizException;
import org.junit.jupiter.api.Test;

class ParticipationPolicyTest {
  @Test
  void aBatchCannotAcquirePermissionsByChangingOrderOrAddingAnAutonomousTrigger() {
    assertThat(ParticipationMode.parse(null)).isEqualTo(ParticipationMode.COLLABORATE);
    assertThatThrownBy(() -> ParticipationMode.parse("UNKNOWN")).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> ParticipationMode.parse(1)).isInstanceOf(BizException.class);
    for (var task : ParticipationMode.values()) {
      for (var message : ParticipationMode.values()) {
        var execution = task.intersect(message);
        assertThat(execution).isEqualTo(message.intersect(task));
        assertThat(execution.readOnly()).isEqualTo(task.readOnly() || message.readOnly());
        if (execution.readOnly()) {
          assertThatThrownBy(execution::requireWrite).isInstanceOf(BizException.class);
          assertThat(ParticipationPolicy.tools(execution.name()))
              .contains("read_messages", "post_message")
              .doesNotContain("claim_task", "create_subtask", "publish_artifact");
          assertThat(ParticipationPolicy.permitsRequest(execution.name(), "unclassified"))
              .isFalse();
          assertThat(ParticipationPolicy.permitsRequest(execution.name(), "read")).isTrue();
        }
      }
    }
    assertThat(ParticipationPolicy.tools("AUTONOMOUS"))
        .isEqualTo(ParticipationPolicy.tools("COLLABORATE"));
    assertThat(ParticipationMode.COLLABORATE.intersect(ParticipationMode.AUTONOMOUS))
        .isEqualTo(ParticipationMode.COLLABORATE);
  }
}
