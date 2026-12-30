package com.cimi.teams.im.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.cimi.teams.iam.api.UserDisabledEvent;
import com.cimi.teams.im.api.CreateTeamChannelCommand;
import com.cimi.teams.org.api.TeamArchivedEvent;
import com.cimi.teams.org.api.TeamCreatedEvent;
import com.cimi.teams.org.api.TeamMemberRemovedEvent;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link ImDomainEventListener} 跨模块事件联动单元测试。 */
class ImDomainEventListenerTest {

  private ImConversationService conversationService;
  private ImDomainEventListener listener;

  @BeforeEach
  void setUp() {
    conversationService = mock(ImConversationService.class);
    listener = new ImDomainEventListener(conversationService);
  }

  @Test
  void listenersDelegateToConversationService() {
    listener.onTeamCreated(TeamCreatedEvent.of("t1", "p1", "研发组", "u1", "m1", "v1"));
    verify(conversationService).createTeamChannel(any(CreateTeamChannelCommand.class));

    listener.onTeamArchived(TeamArchivedEvent.of("t1", "p1", "u1"));
    verify(conversationService).archiveTeamConversations("t1");

    listener.onTeamMemberRemoved(
        TeamMemberRemovedEvent.of("t1", "p1", "m2", "HUMAN", "u2", null, "u1", "left"));
    verify(conversationService).removeMemberFromTeamConversations("t1", "m2", "u2");

    listener.onUserDisabled(UserDisabledEvent.of("u2", "bob", "resigned", "admin", Instant.now()));
    verify(conversationService).kickUserConnections("u2", "REVOKED");
  }
}
