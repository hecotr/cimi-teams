package com.cimi.teams.notification.api;

import com.cimi.teams.platform.core.response.CursorPageResponse;

/**
 * 站内通知模块跨模块对外门面契约（NT-001 ~ NT-003）。
 *
 * <p>其他业务模块（如待办、IM、任务、审批、Guard）通过本接口发送站内通知与查询未读计数，严禁直接访问 {@code notification} 模块内部实现或持久化表。
 */
public interface NotificationFacade {

  /**
   * 发送一条站内通知并发布 {@link NotificationCreatedEvent} 触发实时提醒（NT-001、NT-003）。
   *
   * @param command 发送通知命令
   * @return 已持久化的通知 DTO
   */
  NotificationDto sendNotification(SendNotificationCommand command);

  /**
   * 查询指定用户的未读通知数量（含 99 上限溢出标志，NT-002）。
   *
   * @param userId 用户 ID
   * @return 未读计数 DTO
   */
  UnreadCountDto countUnread(String userId);

  /**
   * 游标分页查询指定用户的站内通知列表（NT-002）。
   *
   * @param userId 用户 ID
   * @param category 可选通知类别筛选
   * @param unreadOnly 是否仅返回未读通知
   * @param cursor 可选下一页游标
   * @param limit 可选每页条数（默认 20，最大 100）
   * @return 游标分页通知响应
   */
  CursorPageResponse<NotificationDto> listMyNotifications(
      String userId, String category, Boolean unreadOnly, String cursor, Integer limit);

  /**
   * 将单条通知标记为已读（含跨用户越权校验与幂等处理，NT-002）。
   *
   * @param userId 当前操作用户 ID
   * @param notificationId 通知主键 ID
   * @return 更新后的通知 DTO
   */
  NotificationDto markRead(String userId, String notificationId);

  /**
   * 将指定用户的全部未读通知标记为已读（NT-002）。
   *
   * @param userId 当前操作用户 ID
   * @return 本次标记为已读的记录条数
   */
  int markAllRead(String userId);
}
