package com.cimi.teams.im.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.im.api.StreamFrameCommand;
import com.cimi.teams.im.api.StreamSnapshotDto;
import com.cimi.teams.im.domain.ActivationTerminalState;
import com.cimi.teams.im.infrastructure.StreamDraftStore;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link ImStreamService} 流式草稿状态与 R5/R6 终结帧单元测试。 */
class ImStreamServiceTest {

  private StreamDraftStore draftStore;
  private WsSessionPushPort wsPushPort;
  private ImStreamService service;

  @BeforeEach
  void setUp() {
    draftStore = mock(StreamDraftStore.class);
    wsPushPort = mock(WsSessionPushPort.class);
    service = new ImStreamService(draftStore, wsPushPort);
  }

  @Test
  void publishDeltaIncrementsSeqAndBroadcastsActivationIdR5() {
    when(draftStore.appendDelta("d1", "hello")).thenReturn(7L);

    service.publishStreamFrame(
        new StreamFrameCommand(
            "STREAM_DELTA",
            "c1",
            "d1",
            "act-1",
            "m-agent",
            1,
            null,
            "hello",
            null,
            null,
            null,
            null,
            null,
            false,
            null,
            null));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
    verify(wsPushPort)
        .broadcastToConversation(eq("c1"), eq("STREAM_DELTA"), payloadCaptor.capture());
    assertThat(payloadCaptor.getValue())
        .containsEntry("draftId", "d1")
        .containsEntry("activationId", "act-1")
        .containsEntry("deltaSeq", 7L)
        .containsEntry("text", "hello");
  }

  @Test
  void completeActivationStreamMapsYieldedWithoutTextToStreamAbortR6() {
    when(draftStore.finishDraft("c1", "d1"))
        .thenReturn(
            Optional.of(
                new StreamSnapshotDto(
                    "d1",
                    "act-1",
                    "c1",
                    "m-agent",
                    null,
                    1,
                    0L,
                    "",
                    List.of(),
                    List.of(),
                    false,
                    Instant.now())));

    service.completeActivationStream(
        "c1", "d1", "act-1", "m-agent", 1, ActivationTerminalState.YIELDED, true, null);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
    verify(wsPushPort)
        .broadcastToConversation(eq("c1"), eq("STREAM_ABORT"), payloadCaptor.capture());
    assertThat(payloadCaptor.getValue())
        .containsEntry("draftId", "d1")
        .containsEntry("activationId", "act-1")
        .containsEntry("reason", "YIELDED");
    assertThat(payloadCaptor.getValue().get("message")).isNull();
  }
}
