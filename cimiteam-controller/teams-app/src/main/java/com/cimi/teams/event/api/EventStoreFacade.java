package com.cimi.teams.event.api;

import java.util.List;

/**
 * 领域事件存储模块对外门面（EV-002）。
 *
 * <p>提供只追加的领域事件持久化记录能力与按团队/事件类型查询事件流的能力。
 */
public interface EventStoreFacade {

  /**
   * 追加记录一条领域事件至 {@code ev_event_store}。
   *
   * @param command 事件记录命令
   * @return 持久化后的事件 DTO
   */
  EventRecordDto recordEvent(RecordEventCommand command);

  /**
   * 按团队 ID、可选事件类型及条数上限倒序查询领域事件流。
   *
   * @param teamId 团队 ID（必填）
   * @param eventType 可选事件类型筛选（为空时不按类型过滤）
   * @param limit 返回条数上限（非正数时取默认值 50，超过 200 时截断为 200）
   * @return 按创建时间倒序排列的事件列表
   */
  List<EventRecordDto> listEvents(String teamId, String eventType, int limit);
}
