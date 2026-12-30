package com.cimi.teams.mailbox.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.McpActiveActivationDto;
import com.cimi.teams.mailbox.domain.MailboxDomainRules;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.task.api.CreateSubtaskCommand;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.workspace.api.ArtifactDto;
import com.cimi.teams.workspace.api.ArtifactVersionDto;
import com.cimi.teams.workspace.api.PublishArtifactCommand;
import com.cimi.teams.workspace.api.PublishArtifactResultDto;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * {@link TeamsMcpToolService} 单元测试（覆盖 R3 去重与 {@code nextSeq}/{@code messageId}、R24 鉴权、R25 {@code
 * chain_depth + 1}）。
 */
class TeamsMcpToolServiceTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 12, 0, 0);

  private MailboxFacade mailboxFacade;
  private ImFacade imFacade;
  private TaskFacade taskFacade;
  private WorkspaceFacade workspaceFacade;
  private TeamsMcpToolService mcpToolService;

  @BeforeEach
  void setUp() {
    mailboxFacade = mock(MailboxFacade.class);
    imFacade = mock(ImFacade.class);
    taskFacade = mock(TaskFacade.class);
    workspaceFacade = mock(WorkspaceFacade.class);
    mcpToolService =
        new TeamsMcpToolService(
            mailboxFacade,
            imFacade,
            taskFacade,
            workspaceFacade,
            mock(com.cimi.teams.grant.api.ResourceAccess.class));
  }

  @Test
  void shouldRejectUnauthorizedMcpCallWithMcp4031R24() {
    when(mailboxFacade.validateMcpSessionAndGetActiveActivation("Bearer bad"))
        .thenThrow(new BizException(TeamsErrorCode.MCP_4031));

    assertThatThrownBy(() -> mcpToolService.readMessages("Bearer bad", "conv-1", 0L, 10))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getCode())
        .isEqualTo(TeamsErrorCode.MCP_4031.code());
  }

  @Test
  void agentCannotReadHistoryBeforeJoiningTask() {
    when(mailboxFacade.validateMcpSessionAndGetActiveActivation("Bearer ok"))
        .thenReturn(activeCtx(2));
    when(imFacade.agentHistoryAfter("conv-1", "member-1")).thenReturn(33L);
    when(imFacade.readMessagesAfterSeq("conv-1", 33L, 20, true))
        .thenReturn(new MessagePageDto(List.of(), 33L, false, 33L));
    var result = mcpToolService.readMessages("Bearer ok", null, 0L, 20);
    assertThat(result.get("nextSeq")).isEqualTo(33L);
    verify(imFacade).readMessagesAfterSeq("conv-1", 33L, 20, true);
  }

  @Test
  void readMessagesShouldReturnMessageIdAndNextSeqR3() {
    when(mailboxFacade.validateMcpSessionAndGetActiveActivation("Bearer ok"))
        .thenReturn(activeCtx(2));
    MessageDto msg =
        new MessageDto(
            "msg-101",
            "conv-1",
            15L,
            "member-2",
            "HUMAN",
            "TEXT",
            "NORMAL",
            "CONVERSATION",
            true,
            Map.of("text", "hello"),
            "hello",
            null,
            null,
            null,
            null,
            0,
            null,
            null,
            null,
            false,
            "NORMAL",
            null,
            null,
            List.of(),
            NOW);
    when(imFacade.readMessagesAfterSeq("conv-1", 10L, 20, true))
        .thenReturn(new MessagePageDto(List.of(msg), 15L, false, 15L));

    Map<String, Object> result = mcpToolService.readMessages("Bearer ok", null, 10L, 20);

    assertThat(result.get("nextSeq")).isEqualTo(15L);
    assertThat(result.get("hasMore")).isEqualTo(false);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> messages = (List<Map<String, Object>>) result.get("messages");
    assertThat(messages).hasSize(1);
    assertThat(messages.get(0).get("messageId")).isEqualTo("msg-101");
  }

  @Test
  void postMessageShouldAutoDedupAndPropagateChainDepthPlusOneR3R25() {
    when(mailboxFacade.validateMcpSessionAndGetActiveActivation("Bearer ok"))
        .thenReturn(activeCtx(2));
    MessageDto sent =
        new MessageDto(
            "msg-202",
            "conv-1",
            16L,
            "member-1",
            "AGENT",
            "MARKDOWN",
            "NORMAL",
            "CONVERSATION",
            true,
            Map.of("markdown", "hi"),
            "hi",
            null,
            null,
            "ACTIVATION",
            "act-1",
            3,
            "act-1",
            null,
            null,
            false,
            "NORMAL",
            null,
            null,
            List.of(),
            NOW);
    when(imFacade.sendMessage(any(SendMessageCommand.class))).thenReturn(sent);

    Map<String, Object> result =
        mcpToolService.postMessage("Bearer ok", null, "hi", List.of("member-2"), null, null);

    assertThat(result.get("messageId")).isEqualTo("msg-202");
    assertThat(result.get("seq")).isEqualTo(16L);

    ArgumentCaptor<SendMessageCommand> captor = ArgumentCaptor.forClass(SendMessageCommand.class);
    verify(imFacade).sendMessage(captor.capture());
    assertThat(captor.getValue().causationType()).isEqualTo("ACTIVATION");
    assertThat(captor.getValue().clientMsgId())
        .isEqualTo(MailboxDomainRules.buildMcpPostMessageDedupKey("act-1", "conv-1", "hi"));
    assertThat(captor.getValue().chainDepth()).isEqualTo(3);
  }

  @Test
  void shouldSupportCreateSubtaskClaimTaskAndPublishArtifact() {
    when(mailboxFacade.validateMcpSessionAndGetActiveActivation("Bearer ok"))
        .thenReturn(activeCtx(1));
    TaskDto task =
        new TaskDto(
            "sub-1",
            "team-1",
            "ts-1",
            "task-1",
            "task-1",
            1,
            "Subtask",
            "Desc",
            null,
            "TODO",
            false,
            null,
            null,
            null,
            null,
            "MEDIUM",
            "member-1",
            "u1",
            "member-1",
            "u1",
            "SELF",
            null,
            null,
            null,
            1,
            "conv-1",
            "ws-1",
            null,
            List.of(),
            false,
            null,
            2,
            NOW,
            NOW);
    when(taskFacade.createSubtask(eq("task-1"), any(CreateSubtaskCommand.class))).thenReturn(task);
    when(taskFacade.claimTask("sub-1", "member-1", 1)).thenReturn(task);
    when(workspaceFacade.ensureTaskWorkspace("team-1", "task-1", "member-1"))
        .thenReturn(
            new WorkspaceDto(
                "ws-1", "TASK", "team-1", "task-1", "/ws/task-1", "ACTIVE", null, NOW));
    ArtifactVersionDto versionDto =
        new ArtifactVersionDto(
            "ver-1",
            "art-1",
            1,
            "out/report.md",
            "file-1",
            "sha256",
            128L,
            "text/markdown",
            "note",
            "PUBLISHED",
            "member-1",
            "act-1",
            NOW);
    when(workspaceFacade.publishArtifactVersion(any(PublishArtifactCommand.class)))
        .thenReturn(
            new PublishArtifactResultDto(
                new ArtifactDto(
                    "art-1",
                    "team-1",
                    "task-1",
                    "task-1",
                    "report.md",
                    null,
                    "TEAM",
                    1,
                    versionDto,
                    "member-1",
                    NOW,
                    1),
                versionDto));

    Map<String, Object> subRes =
        mcpToolService.createSubtask(
            "Bearer ok", null, "Subtask", "Desc", "member-1", "SELF", "MEDIUM", List.of());
    assertThat(subRes.get("taskId")).isEqualTo("sub-1");

    Map<String, Object> claimRes = mcpToolService.claimTask("Bearer ok", "sub-1", 1);
    assertThat(claimRes.get("taskId")).isEqualTo("sub-1");
    assertThat(claimRes.get("version")).isEqualTo(2);

    Map<String, Object> artRes =
        mcpToolService.publishArtifact(
            "Bearer ok", null, "out/report.md", "report.md", null, "note", "TEAM");
    assertThat(artRes.get("artifactId")).isEqualTo("art-1");
    assertThat(artRes.get("versionId")).isEqualTo("ver-1");
    assertThat(artRes.get("versionNo")).isEqualTo(1);
  }

  private static McpActiveActivationDto activeCtx(int chainDepth) {
    return new McpActiveActivationDto(
        "act-1", "ms-1", "ts-1", "team-1", "member-1", "worker-1", "conv-1", "task-1", chainDepth);
  }
}
