package com.cimi.teams.project.application;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberInvitation;
import com.cimi.teams.project.api.SharedProjectDto;
import com.cimi.teams.project.infrastructure.ProjectJoinMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectJoinRequests {
  public record Pending(String id, String userId, String displayName) {}

  private final ProjectJoinMapper requests;
  private final ProjectFacade projects;
  private final IamFacade users;
  private final ProjectMemberInvitation invitations;

  public ProjectJoinRequests(
      ProjectJoinMapper requests,
      ProjectFacade projects,
      IamFacade users,
      ProjectMemberInvitation invitations) {
    this.requests = requests;
    this.projects = projects;
    this.users = users;
    this.invitations = invitations;
  }

  @Transactional(readOnly = true)
  public List<SharedProjectDto> discover(String actor) {
    users.requireActiveUser(actor);
    return requests.discover(actor);
  }

  private void lockOpen(String project) {
    if (requests.lockOpen(project) == null)
      throw new BizException(CommonErrorCode.COMMON_4040, "工作空间未开放申请");
  }

  private void requireAdmin(String actor, String project) {
    if (!projects.hasProjectAdminRole(project, actor))
      throw new BizException(CommonErrorCode.COMMON_4030);
  }

  @Transactional
  public void request(String actor, String project) {
    users.requireActiveUser(actor);
    lockOpen(project);
    if (projects.isProjectMember(project, actor))
      throw new BizException(CommonErrorCode.COMMON_4091, "已经是工作空间成员");
    requests.request(IdGenerator.nextId(), project, actor);
  }

  @Transactional(readOnly = true)
  public List<Pending> pending(String actor, String project) {
    users.requireActiveUser(actor);
    requireAdmin(actor, project);
    return requests.pending(project).stream()
        .map(
            r ->
                new Pending(
                    r.id(),
                    r.userId(),
                    users.findUserById(r.userId()).map(u -> u.displayName()).orElse(r.userId())))
        .toList();
  }

  @Transactional
  public void decide(String actor, String project, String id, boolean approve) {
    users.requireActiveUser(actor);
    lockOpen(project);
    requireAdmin(actor, project);
    String applicant = requests.applicant(project, id);
    if (applicant == null || projects.isProjectMember(project, applicant))
      throw new BizException(CommonErrorCode.COMMON_4090, "申请已处理或已失效");
    if (requests.decide(project, id, approve ? "APPROVED" : "DECLINED", actor) != 1)
      throw new BizException(CommonErrorCode.COMMON_4090, "申请已变更");
    // An invitation failure rolls back the decision, leaving the request reviewable.
    if (approve) invitations.invite(actor, project, applicant);
  }
}
