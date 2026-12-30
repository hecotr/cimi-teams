package com.cimi.teams.im.application;

import com.cimi.teams.im.api.MentionInput;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImAttachments {
  public record Upload(String name, byte[] bytes) {}

  public record Submission(
      String clientMsgId,
      String interactionMode,
      Map<String, Object> content,
      List<MentionInput> mentions,
      List<Upload> uploads) {}

  private final ImMessageService messages;
  private final JdbcTemplate db;

  public ImAttachments(ImMessageService messages, JdbcTemplate db) {
    this.messages = messages;
    this.db = db;
  }

  @Transactional
  public MessageDto send(String conversation, String user, Submission request) {
    if (request.clientMsgId() == null
        || request.clientMsgId().isBlank()
        || request.content() == null
        || request.uploads() == null
        || request.uploads().isEmpty()
        || request.uploads().size() > 8)
      throw new BizException(CommonErrorCode.COMMON_4000, "请附上 1 至 8 个文件");
    var files = new ArrayList<Map<String, Object>>();
    int size = 0;
    for (var file : request.uploads()) {
      if (file == null
          || file.name() == null
          || file.name().isBlank()
          || file.name().length() > 255
          || file.name().contains("/")
          || file.name().contains("\\")
          || file.bytes() == null
          || file.bytes().length > 1048576
          || (size += file.bytes().length) > 2097152)
        throw new BizException(CommonErrorCode.COMMON_4000, "请检查文件名、单件 1 MB 及总计 2 MB 的限制");
      files.add(Map.of("id", files.size(), "name", file.name(), "size", file.bytes().length));
    }
    var content = new HashMap<>(request.content());
    content.put("files", files);
    var message =
        messages.sendHumanMessage(
            conversation,
            user,
            request.clientMsgId(),
            "TEXT",
            request.interactionMode(),
            content,
            request.mentions(),
            null,
            null);
    if (!"NORMAL".equals(message.status()) || !files.equals(message.content().get("files")))
      throw new BizException(CommonErrorCode.COMMON_4090, "此消息已撤回或附件内容已变更");
    for (int i = 0; i < files.size(); i++) {
      var bytes = request.uploads().get(i).bytes();
      int saved =
          db.update(
              """
        insert into im_attachment(message_id,position,payload,create_by) values(?,?,?,?)
        on conflict(message_id,position) do nothing
        """,
              message.id(),
              i,
              bytes,
              user);
      if (saved == 0 && !java.util.Arrays.equals(bytes, fetch(message.id(), i)))
        throw new BizException(CommonErrorCode.COMMON_4090, "此消息附件已存在，请重新发送");
    }
    return message;
  }

  public byte[] download(String conversation, String user, String messageId, int index) {
    var message = messages.getMessage(conversation, messageId, user);
    if (!"NORMAL".equals(message.status()))
      throw new BizException(CommonErrorCode.COMMON_4040, "消息已撤回");
    return fetch(messageId, index);
  }

  private byte[] fetch(String messageId, int index) {
    var rows =
        db.query(
            "select payload from im_attachment where message_id=? and position=?",
            (rs, n) -> rs.getBytes(1),
            messageId,
            index);
    if (rows.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4040, "消息附件不存在");
    return rows.get(0);
  }
}
