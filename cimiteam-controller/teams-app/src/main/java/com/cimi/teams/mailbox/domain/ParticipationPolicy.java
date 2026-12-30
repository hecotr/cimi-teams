package com.cimi.teams.mailbox.domain;

import com.cimi.teams.im.api.ParticipationMode;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 参与方式是执行上限，不能替代工具、任务或资源本身的权限检查。 */
public final class ParticipationPolicy {
  private ParticipationPolicy() {}

  private static final List<String> READ =
      List.of(
          "read_messages",
          "get_shared_context",
          "search_context",
          "post_message",
          "check_resource_access");
  private static final List<String> STANDARD =
      List.of(
          "read_messages",
          "get_shared_context",
          "search_context",
          "post_message",
          "create_subtask",
          "claim_task",
          "publish_artifact",
          "check_resource_access");
  private static final Set<String> READ_KINDS =
      Set.of(
          "read",
          "read_file",
          "search",
          "list",
          "read_messages",
          "get_shared_context",
          "search_context");

  public static List<String> tools(String mode) {
    return ParticipationMode.parse(mode).readOnly() ? READ : STANDARD;
  }

  public static boolean permitsRequest(String mode, String kind) {
    return !ParticipationMode.parse(mode).readOnly()
        || (kind != null && READ_KINDS.contains(kind.toLowerCase(Locale.ROOT)));
  }
}
