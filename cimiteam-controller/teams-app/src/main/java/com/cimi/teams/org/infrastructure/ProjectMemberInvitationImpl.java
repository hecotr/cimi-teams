package com.cimi.teams.org.infrastructure;

import com.cimi.teams.org.application.MembershipInvitations;
import com.cimi.teams.project.api.ProjectMemberInvitation;
import org.springframework.stereotype.Component;

@Component
public class ProjectMemberInvitationImpl implements ProjectMemberInvitation {
  private final MembershipInvitations invitations;

  public ProjectMemberInvitationImpl(MembershipInvitations invitations) {
    this.invitations = invitations;
  }

  @Override
  public void invite(String actor, String project, String user) {
    invitations.send(actor, project, null, user, "MEMBER");
  }
}
