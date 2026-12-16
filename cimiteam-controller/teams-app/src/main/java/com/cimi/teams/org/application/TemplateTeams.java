package com.cimi.teams.org.application;

import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.org.api.TeamProvisioning;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TemplateTeams implements TeamProvisioning {
  private final OrgApplicationService org;
  private final AgentFacade agents;

  TemplateTeams(OrgApplicationService org, AgentFacade agents) {
    this.org = org;
    this.agents = agents;
  }

  @Transactional
  public Created create(
      String project, String name, String actor, List<Slot> slots, Map<String, String> bindings) {
    var required =
        slots.stream()
            .filter(s -> !"OWNER".equals(s.type()))
            .map(Slot::key)
            .collect(Collectors.toSet());
    if (bindings == null || !required.equals(bindings.keySet()))
      throw new BizException(CommonErrorCode.COMMON_4000, "请逐一绑定模板角色");
    String team =
        org.createTeam(actor, false, new CreateTeamCommand(project, name, null, null, null)).id();
    var owner = org.findHumanMember(team, actor).orElseThrow();
    Map<String, String> ids = new HashMap<>();
    for (var slot : slots) {
      if ("OWNER".equals(slot.type())) {
        if (slot.responsibility() != null)
          org.updateMember(
              team,
              owner.id(),
              actor,
              false,
              new UpdateTeamMemberCommand(null, null, slot.responsibility(), owner.version()));
        ids.put(slot.key(), owner.id());
      } else {
        boolean agent = "AGENT".equals(slot.type());
        String id = bindings.get(slot.key());
        if (id == null
            || id.isBlank()
            || !id.equals(id.strip())
            || (agent && agents.findActiveProfile(id).isEmpty()))
          throw new BizException(CommonErrorCode.COMMON_4000, "角色绑定无效或 Agent 未启用");
        var item =
            new AddTeamMemberItem(
                slot.type(),
                agent ? null : id,
                agent ? id : null,
                agent ? slot.displayName() : null,
                "MEMBER",
                slot.responsibility());
        ids.put(slot.key(), org.addMembers(team, actor, false, List.of(item)).get(0).id());
      }
    }
    for (var slot : slots)
      if (slot.leader()) org.setLeader(team, ids.get(slot.key()), actor, false);
    return new Created(team, Map.copyOf(ids));
  }

  @Transactional
  public TeamSummaryDto confirm(String team, String actor) {
    org.createVersion(team, actor, false, new CreateTeamVersionCommand("由模板初始化", null));
    return org.getTeamDetail(team, actor, false);
  }
}
