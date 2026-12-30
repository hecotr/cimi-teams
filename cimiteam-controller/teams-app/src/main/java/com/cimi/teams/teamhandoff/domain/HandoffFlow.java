package com.cimi.teams.teamhandoff.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;

public final class HandoffFlow {
  private HandoffFlow() {}

  public enum Status {
    SENT,
    NEEDS_INFO,
    ACCEPTED,
    REJECTED,
    FAILED,
    CANCELLED,
    RETURNED,
    CONFIRMED,
    REVOKED
  }

  public enum Action {
    REQUEST_INFO,
    SUPPLEMENT,
    ACCEPT,
    REJECT,
    PROGRESS,
    RETURN,
    FAIL,
    REVISE,
    CONFIRM,
    CANCEL
  }

  public static List<Action> allowed(Status state, boolean provider, boolean question) {
    return switch (state) {
      case SENT ->
          !provider
              ? List.of(Action.CANCEL)
              : List.of(
                  question ? Action.RETURN : Action.ACCEPT, Action.REQUEST_INFO, Action.REJECT);
      case NEEDS_INFO ->
          provider ? List.of(Action.REJECT) : List.of(Action.SUPPLEMENT, Action.CANCEL);
      case ACCEPTED ->
          provider ? List.of(Action.PROGRESS, Action.RETURN, Action.FAIL) : List.of(Action.CANCEL);
      case RETURNED -> provider ? List.of() : List.of(Action.CONFIRM, Action.REVISE, Action.CANCEL);
      default -> List.of();
    };
  }

  public static Status next(Status state, boolean provider, boolean question, Action action) {
    if (!allowed(state, provider, question).contains(action))
      throw new BizException(CommonErrorCode.COMMON_4090, "当前状态或委托方向不允许该操作");
    return switch (action) {
      case REQUEST_INFO -> Status.NEEDS_INFO;
      case SUPPLEMENT -> Status.SENT;
      case ACCEPT, PROGRESS -> Status.ACCEPTED;
      case REJECT -> Status.REJECTED;
      case RETURN -> Status.RETURNED;
      case FAIL -> Status.FAILED;
      case REVISE -> question ? Status.SENT : Status.ACCEPTED;
      case CONFIRM -> Status.CONFIRMED;
      case CANCEL -> Status.CANCELLED;
    };
  }
}
