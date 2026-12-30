package com.cimi.teams.task.domain;

import static org.junit.jupiter.api.Assertions.*;

import com.cimi.teams.platform.core.error.BizException;
import org.junit.jupiter.api.Test;

class StageProgressTest {
  @Test
  void approvalCannotBeReusedAfterRollback() {
    var initial = new StageProgress(0, 0, false);
    assertThrows(BizException.class, () -> initial.advance(3, true, true));
    var next = initial.approve().advance(3, true, true);
    assertEquals(1, next.position());
    var back = next.rollback();
    assertEquals(0, back.position());
    assertEquals(3, back.revision());
    assertThrows(BizException.class, () -> back.advance(3, true, true));
  }

  @Test
  void edgesAndUnfinishedChildrenBlockMovement() {
    var start = new StageProgress(0, 0, false);
    assertThrows(BizException.class, start::rollback);
    assertThrows(BizException.class, () -> start.advance(2, false, false));
    assertThrows(BizException.class, () -> new StageProgress(1, 2, true).advance(2, true, true));
  }
}
