package com.cimi.teams.teamhandoff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.teamhandoff.domain.HandoffFlow;
import com.cimi.teams.teamhandoff.domain.HandoffFlow.Action;
import com.cimi.teams.teamhandoff.domain.HandoffFlow.Status;
import java.util.List;
import org.junit.jupiter.api.Test;

class HandoffFlowTest {
  @Test
  void providerAndCallerOwnSeparateDecisions() {
    var sent = HandoffFlow.next(Status.SENT, true, false, Action.REQUEST_INFO);
    assertThat(sent).isEqualTo(Status.NEEDS_INFO);
    assertThat(HandoffFlow.next(sent, false, false, Action.SUPPLEMENT)).isEqualTo(Status.SENT);
    assertThatThrownBy(() -> HandoffFlow.next(Status.SENT, false, false, Action.ACCEPT))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> HandoffFlow.next(Status.SENT, true, false, Action.RETURN))
        .isInstanceOf(BizException.class);
    var accepted = HandoffFlow.next(Status.SENT, true, false, Action.ACCEPT);
    assertThat(HandoffFlow.next(accepted, true, false, Action.PROGRESS)).isEqualTo(Status.ACCEPTED);
    var returned = HandoffFlow.next(accepted, true, false, Action.RETURN);
    assertThat(HandoffFlow.next(returned, false, false, Action.REVISE)).isEqualTo(Status.ACCEPTED);
    assertThatThrownBy(() -> HandoffFlow.next(returned, true, false, Action.CONFIRM))
        .isInstanceOf(BizException.class);
    assertThat(HandoffFlow.next(returned, false, false, Action.CONFIRM))
        .isEqualTo(Status.CONFIRMED);
  }

  @Test
  void questionsNeverCreateProviderTasks() {
    assertThatThrownBy(() -> HandoffFlow.next(Status.SENT, true, true, Action.ACCEPT))
        .isInstanceOf(BizException.class);
    var answered = HandoffFlow.next(Status.SENT, true, true, Action.RETURN);
    assertThat(HandoffFlow.next(answered, false, true, Action.REVISE)).isEqualTo(Status.SENT);
  }

  @Test
  void terminalRequestsCannotBeReopenedFromEitherSide() {
    assertThat(HandoffFlow.next(Status.SENT, true, false, Action.REJECT))
        .isEqualTo(Status.REJECTED);
    assertThat(HandoffFlow.next(Status.ACCEPTED, true, false, Action.FAIL))
        .isEqualTo(Status.FAILED);
    assertThat(HandoffFlow.next(Status.ACCEPTED, false, false, Action.CANCEL))
        .isEqualTo(Status.CANCELLED);
    for (Status status :
        List.of(
            Status.FAILED, Status.CANCELLED, Status.REJECTED, Status.REVOKED, Status.CONFIRMED)) {
      for (boolean provider : List.of(true, false)) {
        assertThat(HandoffFlow.allowed(status, provider, true)).isEmpty();
        assertThat(HandoffFlow.allowed(status, provider, false)).isEmpty();
      }
    }
  }
}
