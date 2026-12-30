package com.cimi.teams.context.api;

import java.util.List;
import java.util.Optional;

/**
 * 共享上下文模块对外门面（CX-001 ~ CX-003）。
 *
 * <p>供会话、执行引擎、MCP 工具等其他业务模块查询会话最新分段摘要、写入新摘要，以及读写作用域共享上下文条目。
 */
public interface ContextFacade {

  /**
   * 获取指定会话的最新有效（未被替代）分段摘要。
   *
   * @param conversationId 会话 ID
   * @return 最新有效摘要；若尚无摘要则返回 {@link Optional#empty()}
   */
  Optional<ContextSummaryDto> getLatestSummary(String conversationId);

  /**
   * 写入新的会话分段摘要，并将同会话下被覆盖（{@code toSeq <= 新 toSeq}）的历史有效摘要标记为 {@code superseded = true}。
   *
   * @param command 摘要写入命令
   * @return 持久化后的最新摘要 DTO
   */
  ContextSummaryDto upsertSummary(UpsertContextSummaryCommand command);

  /**
   * 按作用域类型与作用域 ID 查询共享上下文条目列表（按创建时间倒序）。
   *
   * @param scopeType 作用域类型（{@code CONVERSATION}/{@code TEAM}/{@code TASK}/{@code SESSION}）
   * @param scopeId 作用域实体 ID
   * @return 上下文条目列表
   */
  List<ContextItemDto> listContextItems(String scopeType, String scopeId);

  /**
   * 新增一条共享上下文条目。
   *
   * @param command 新增上下文条目命令
   * @return 持久化后的上下文条目 DTO
   */
  ContextItemDto addContextItem(AddContextItemCommand command);

  /**
   * 获取指定会话的聚合上下文视图（最新有效摘要 + 会话级上下文条目）。
   *
   * @param conversationId 会话 ID
   * @return 会话聚合上下文 DTO
   */
  ConversationContextDto getConversationContext(String conversationId);
}
