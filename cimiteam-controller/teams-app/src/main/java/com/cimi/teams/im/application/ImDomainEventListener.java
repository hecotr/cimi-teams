package com.cimi.teams.im.application;

import com.cimi.teams.iam.api.UserDisabledEvent;
import com.cimi.teams.im.api.CreateTeamChannelCommand;
import com.cimi.teams.org.api.TeamArchivedEvent;
import com.cimi.teams.org.api.TeamCreatedEvent;
import com.cimi.teams.org.api.TeamMemberAddedEvent;
import com.cimi.teams.org.api.TeamMemberRemovedEvent;
import java.util.List;
import java.util.Objects;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * IM 模块跨模块领域事件监听器。
 *
 * <p>严格通过 {@code org.api} 与 {@code iam.api} 公开事件联动：
 *
 * <ul>
 *   <li>{@link TeamCreatedEvent}：自动创建团队默认主群（IM-001）。
 *   <li>{@link TeamArchivedEvent}：归档团队下全部活跃会话并广播 {@code CONV_UPDATED}（R14）。
 *   <li>{@link TeamMemberRemovedEvent}：将该成员从团队会话移除并推送 {@code KICK(REMOVED)}（IM-008 / IM-044）。
 *   <li>{@link UserDisabledEvent}：强制断开该用户全部 WebSocket 连接并推送 {@code KICK(REVOKED)}（ACC-009 /
 *       IM-044）。
 * </ul>
 */
@Component
public class ImDomainEventListener {

  private final ImConversationService conversationService;

  /**
   * 构造跨模块事件监听器。
   *
   * @param conversationService 会话应用服务
   */
  public ImDomainEventListener(ImConversationService conversationService) {
    this.conversationService =
        Objects.requireNonNull(conversationService, "conversationService must not be null");
  }

  @EventListener
  public void onTeamMemberAdded(TeamMemberAddedEvent event) {
    conversationService.joinDefaultChannel(event.teamId(), event.memberId());
  }

  /**
   * 监听团队创建事件，自动建立团队默认群组（IM-001）。
   *
   * @param event 团队创建事件
   */
  @EventListener
  public void onTeamCreated(TeamCreatedEvent event) {
    String channelName =
        (event.teamName() == null || event.teamName().isBlank())
            ? "默认群组"
            : event.teamName().trim() + " 主群";
    conversationService.createTeamChannel(
        new CreateTeamChannelCommand(
            event.teamId(),
            null,
            channelName,
            "团队默认群组",
            true,
            "ALL",
            List.of(),
            event.ownerUserId()));
  }

  /**
   * 监听团队归档事件，归档团队下全部会话（R14）。
   *
   * @param event 团队归档事件
   */
  @EventListener
  public void onTeamArchived(TeamArchivedEvent event) {
    conversationService.archiveTeamConversations(event.teamId());
  }

  /**
   * 监听团队成员移除事件，同步移出会话成员并触发 KICK（IM-008 / IM-044）。
   *
   * @param event 团队成员移除事件
   */
  @EventListener
  public void onTeamMemberRemoved(TeamMemberRemovedEvent event) {
    conversationService.removeMemberFromTeamConversations(
        event.teamId(), event.memberId(), event.userId());
  }

  /**
   * 监听用户停用事件，强制断开该用户的全部在线 WebSocket 连接（ACC-009 / IM-044）。
   *
   * @param event 用户停用事件
   */
  @EventListener
  public void onUserDisabled(UserDisabledEvent event) {
    conversationService.kickUserConnections(event.userId(), "REVOKED");
  }
}
