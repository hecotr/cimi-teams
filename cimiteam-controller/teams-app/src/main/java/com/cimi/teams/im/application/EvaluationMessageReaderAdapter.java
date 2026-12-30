package com.cimi.teams.im.application;

import com.cimi.teams.im.api.EvaluationMessageReader;
import com.cimi.teams.im.api.MessageDto;
import org.springframework.stereotype.Service;

@Service
public class EvaluationMessageReaderAdapter implements EvaluationMessageReader {
  private final ImMessageService messages;

  public EvaluationMessageReaderAdapter(ImMessageService messages) {
    this.messages = messages;
  }

  @Override
  public MessageDto read(String conversationId, String messageId, String userId) {
    return messages.getMessage(conversationId, messageId, userId);
  }
}
