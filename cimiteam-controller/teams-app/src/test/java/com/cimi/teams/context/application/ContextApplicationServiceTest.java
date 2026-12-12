package com.cimi.teams.context.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.context.api.AddContextItemCommand;
import com.cimi.teams.context.api.ContextItemDto;
import com.cimi.teams.context.api.ContextSummaryDto;
import com.cimi.teams.context.api.ConversationContextDto;
import com.cimi.teams.context.api.UpsertContextSummaryCommand;
import com.cimi.teams.context.infrastructure.ContextItemEntity;
import com.cimi.teams.context.infrastructure.ContextItemMapper;
import com.cimi.teams.context.infrastructure.ContextSummaryEntity;
import com.cimi.teams.context.infrastructure.ContextSummaryMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link ContextApplicationService} 单元测试。 */
class ContextApplicationServiceTest {

  private ContextSummaryMapper summaryMapper;
  private ContextItemMapper itemMapper;
  private ContextApplicationService service;

  @BeforeEach
  void setUp() {
    summaryMapper = mock(ContextSummaryMapper.class);
    itemMapper = mock(ContextItemMapper.class);
    service = new ContextApplicationService(summaryMapper, itemMapper);
  }

  @Test
  void upsertSummarySupersedesPreviousAndInsertsNewSummary() {
    when(summaryMapper.update(isNull(), any())).thenReturn(1);
    when(summaryMapper.insert(any(ContextSummaryEntity.class))).thenReturn(1);

    ContextSummaryDto dto =
        service.upsertSummary(
            new UpsertContextSummaryCommand("conv-1", 1L, 30L, "  阶段性摘要内容  ", "gpt-4o-mini"));

    assertThat(dto.id()).isNotBlank();
    assertThat(dto.conversationId()).isEqualTo("conv-1");
    assertThat(dto.fromSeq()).isEqualTo(1L);
    assertThat(dto.toSeq()).isEqualTo(30L);
    assertThat(dto.summary()).isEqualTo("阶段性摘要内容");
    assertThat(dto.model()).isEqualTo("gpt-4o-mini");
    assertThat(dto.superseded()).isFalse();

    verify(summaryMapper).update(isNull(), any());
    ArgumentCaptor<ContextSummaryEntity> captor =
        ArgumentCaptor.forClass(ContextSummaryEntity.class);
    verify(summaryMapper).insert(captor.capture());
    assertThat(captor.getValue().getSuperseded()).isFalse();
    assertThat(captor.getValue().getToSeq()).isEqualTo(30L);
  }

  @Test
  void getLatestSummaryReturnsEmptyWhenNotFound() {
    when(summaryMapper.selectOne(any())).thenReturn(null);

    Optional<ContextSummaryDto> result = service.getLatestSummary("conv-404");

    assertThat(result).isEmpty();
  }

  @Test
  void addContextItemAndListContextItemsPersistAndReturnDtos() {
    when(itemMapper.insert(any(ContextItemEntity.class))).thenReturn(1);

    ContextItemDto created =
        service.addContextItem(
            new AddContextItemCommand(
                "conversation", "conv-1", "decision", "采用六边形架构", "domain 层零框架依赖", "TASK", "t-1"));

    assertThat(created.id()).isNotBlank();
    assertThat(created.scopeType()).isEqualTo("CONVERSATION");
    assertThat(created.itemType()).isEqualTo("DECISION");
    assertThat(created.version()).isEqualTo(1);

    ContextItemEntity entity = new ContextItemEntity();
    entity.setId(created.id());
    entity.setScopeType("CONVERSATION");
    entity.setScopeId("conv-1");
    entity.setItemType("DECISION");
    entity.setTitle("采用六边形架构");
    entity.setContent("domain 层零框架依赖");
    entity.setVersion(1);
    entity.setCreateTime(LocalDateTime.of(2026, 12, 12, 12, 0, 0));
    when(itemMapper.selectList(any())).thenReturn(List.of(entity));

    List<ContextItemDto> listed = service.listContextItems("CONVERSATION", "conv-1");
    assertThat(listed).hasSize(1);
    assertThat(listed.get(0).title()).isEqualTo("采用六边形架构");
  }

  @Test
  void getConversationContextCombinesSummaryAndItems() {
    ContextSummaryEntity summary = new ContextSummaryEntity();
    summary.setId("sum-1");
    summary.setConversationId("conv-1");
    summary.setFromSeq(1L);
    summary.setToSeq(20L);
    summary.setSummary("已完成表结构设计");
    summary.setSuperseded(Boolean.FALSE);
    when(summaryMapper.selectOne(any())).thenReturn(summary);

    ContextItemEntity item = new ContextItemEntity();
    item.setId("item-1");
    item.setScopeType("CONVERSATION");
    item.setScopeId("conv-1");
    item.setItemType("GOAL");
    item.setTitle("一期上线目标");
    item.setContent("完成 4 个支撑模块");
    item.setVersion(1);
    when(itemMapper.selectList(any())).thenReturn(List.of(item));

    ConversationContextDto context = service.getConversationContext("conv-1");
    assertThat(context.conversationId()).isEqualTo("conv-1");
    assertThat(context.latestSummary()).isNotNull();
    assertThat(context.latestSummary().toSeq()).isEqualTo(20L);
    assertThat(context.items()).hasSize(1);
  }

  @Test
  void nullCommandsThrowBadRequest() {
    assertThatThrownBy(() -> service.upsertSummary(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> service.addContextItem(null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
