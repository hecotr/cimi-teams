package com.cimi.teams.search.application;

import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MessageIndex;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class SearchAccess {
  private final OrgFacade org;
  private final MessageIndex messages;
  private final ImFacade im;

  public SearchAccess(OrgFacade org, MessageIndex messages, ImFacade im) {
    this.org = org;
    this.messages = messages;
    this.im = im;
  }

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "无权搜索该范围");
  }

  private List<MessageIndex.Scope> scopes(String user, String team) {
    org.requireActiveTeam(team);
    var member =
        org.findHumanMember(team, user)
            .filter(m -> "ACTIVE".equals(m.status()))
            .orElseThrow(SearchAccess::denied);
    return messages.humanScopes(team, user, member.id());
  }

  long firstVisible(String user, String conversation) {
    String team =
        im.visibleConversation(conversation, user).orElseThrow(SearchAccess::denied).teamId();
    return scopes(user, team).stream()
        .filter(s -> conversation.equals(s.conversation()))
        .findFirst()
        .orElseThrow(SearchAccess::denied)
        .minimumSeq();
  }

  Set<String> conversations(String user, String team) {
    return scopes(user, team).stream()
        .map(MessageIndex.Scope::conversation)
        .collect(Collectors.toSet());
  }
}
