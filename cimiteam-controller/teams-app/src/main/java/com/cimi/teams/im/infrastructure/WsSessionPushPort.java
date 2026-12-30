package com.cimi.teams.im.infrastructure;

import java.util.Map;

/**
 * WebSocket 实时帧推送出站端口。
 *
 * <p>当进程启用 {@code GATEWAY} 角色时由 {@code ImWebSocketHandler} 实现；在仅启用 {@code API} 或 {@code CORE}
 * 角色时，应用层通过 {@code ObjectProvider<WsSessionPushPort>} 容错调用。
 */
public interface WsSessionPushPort {
  java.util.Set<String> connectedUsers();

  /**
   * 向已订阅指定会话的所有在线连接广播业务帧（如 {@code PUSH}、{@code CONV_UPDATED}、{@code STREAM_*}）。
   *
   * @param conversationId 会话 ID
   * @param frameType 帧类型（{@code t}）
   * @param data 帧载荷（{@code data}）
   */
  void broadcastToConversation(String conversationId, String frameType, Map<String, Object> data);

  /**
   * 向指定用户的在线连接发送帧（可选排除触发本次操作的那一条连接，用于多端 {@code UNREAD} 同步，R9）。
   *
   * @param userId 目标用户 ID
   * @param excludeSessionId 需要排除的 WebSocket 会话 ID（可为 {@code null}）
   * @param frameType 帧类型（{@code t}）
   * @param conversationId 关联会话 ID（可为 {@code null}）
   * @param data 帧载荷（{@code data}）
   */
  void sendToUser(
      String userId,
      String excludeSessionId,
      String frameType,
      String conversationId,
      Map<String, Object> data);

  /**
   * 强制取消指定用户在某会话的订阅并推送 {@code KICK(scope=CONVERSATION)}（IM-008 / IM-010 / IM-044）。
   *
   * @param userId 目标用户 ID（为 {@code null} 时踢出该会话下全部已订阅连接，如会话归档）
   * @param conversationId 会话 ID
   * @param reason 踢出原因（如 {@code REMOVED} / {@code ARCHIVED}）
   */
  void kickFromConversation(String userId, String conversationId, String reason);

  /**
   * 强制断开指定用户的全部在线连接并推送 {@code KICK(scope=CONNECTION)}（IM-044 / ACC-009）。
   *
   * @param userId 目标用户 ID
   * @param reason 踢出原因（如 {@code REVOKED} / {@code LOGOUT} / {@code TOKEN_EXPIRED}）
   */
  void kickUserConnections(String userId, String reason);
}
