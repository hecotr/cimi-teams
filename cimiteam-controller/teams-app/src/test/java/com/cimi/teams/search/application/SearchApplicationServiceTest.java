package com.cimi.teams.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.search.api.MessageSearchResultDto;
import com.cimi.teams.search.api.TaskSearchResultDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link SearchApplicationService} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class SearchApplicationServiceTest {

  @Mock private SearchAccess access;
  @Mock private ImFacade imFacade;
  @Mock private TaskFacade taskFacade;

  private SearchApplicationService service;

  @BeforeEach
  void setUp() {
    service = new SearchApplicationService(imFacade, taskFacade, access);
  }

  @Test
  void searchConversationMessagesFiltersThroughImFacadeAndPreservesSeq() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 10, 30);
    MessageDto m1 = sampleMessage("msg-1", "conv-1", 1L, "m-1", "讨论登录鉴权改造", "NORMAL", now);
    MessageDto m2 = sampleMessage("msg-2", "conv-1", 2L, "m-2", "已撤回的登录鉴权消息", "RECALLED", now);
    MessageDto m3 = sampleMessage("msg-3", "conv-1", 3L, "m-1", "午饭吃什么", "NORMAL", now);
    when(imFacade.readMessagesAfterSeq("conv-1", 0L, 200, false))
        .thenReturn(new MessagePageDto(List.of(m1, m2, m3), 3L, false, 3L));

    MessageSearchResultDto result =
        service.searchConversationMessages("user", "conv-1", "登录鉴权", "m-1", null, null, 0L, 10);

    assertThat(result.items()).hasSize(1);
    assertThat(result.items().get(0).messageId()).isEqualTo("msg-1");
    assertThat(result.items().get(0).seq()).isEqualTo(1L);
    assertThat(result.scannedToSeq()).isEqualTo(3L);
    assertThat(result.hasMore()).isFalse();
  }

  @Test
  void searchTeamTasksFiltersThroughTaskFacade() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 11, 0);
    TaskDto t1 =
        sampleTask("t-1", "team-1", "实现搜索模块", "支持会话消息与任务搜索", "IN_PROGRESS", "HIGH", "m-1", now);
    TaskDto t2 = sampleTask("t-2", "team-1", "数据库备份脚本", "定时备份任务", "TODO", "LOW", "m-2", now);
    when(access.conversations("user", "team-1")).thenReturn(java.util.Set.of("conv-task-1"));
    when(taskFacade.listTasksByTeam("team-1")).thenReturn(List.of(t1, t2));

    TaskSearchResultDto result =
        service.searchTeamTasks("user", "team-1", "搜索", "IN_PROGRESS", "HIGH", "m-1", 10);

    assertThat(result.totalMatched()).isEqualTo(1);
    assertThat(result.items()).hasSize(1);
    assertThat(result.items().get(0).taskId()).isEqualTo("t-1");
  }

  private static MessageDto sampleMessage(
      String id,
      String convId,
      long seq,
      String senderMemberId,
      String text,
      String status,
      LocalDateTime createTime) {
    return new MessageDto(
        id,
        convId,
        seq,
        senderMemberId,
        "HUMAN",
        "TEXT",
        "NORMAL",
        "CONVERSATION",
        true,
        Map.of("text", text),
        text,
        null,
        null,
        null,
        null,
        0,
        null,
        null,
        null,
        false,
        status,
        null,
        null,
        List.of(),
        createTime);
  }

  private static TaskDto sampleTask(
      String id,
      String teamId,
      String title,
      String description,
      String status,
      String priority,
      String assignee,
      LocalDateTime now) {
    return new TaskDto(
        id,
        teamId,
        "sess-1",
        id,
        null,
        0,
        title,
        description,
        null,
        status,
        false,
        null,
        null,
        null,
        null,
        priority,
        "m-1",
        "m-1",
        assignee,
        "m-1",
        "MANUAL",
        null,
        now,
        null,
        0,
        "conv-task-1",
        "ws-1",
        null,
        List.of(),
        false,
        null,
        0,
        now,
        now);
  }
}
