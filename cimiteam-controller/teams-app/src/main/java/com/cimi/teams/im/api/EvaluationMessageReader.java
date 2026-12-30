package com.cimi.teams.im.api;

/** Evaluations must check the current reader's membership and visible history on every replay. */
public interface EvaluationMessageReader {
  MessageDto read(String conversationId, String messageId, String userId);
}
