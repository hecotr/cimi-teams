package com.cimi.teams.project.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectMemberInvitation;
import com.cimi.teams.project.api.SharedProjectDto;
import com.cimi.teams.project.infrastructure.ProjectJoinMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProjectJoinRequestsTest {
  private final ProjectJoinMapper rows = mock(ProjectJoinMapper.class);
  private final ProjectFacade projects = mock(ProjectFacade.class);
  private final IamFacade users = mock(IamFacade.class);
  private final ProjectMemberInvitation invitations = mock(ProjectMemberInvitation.class);
  private final ProjectJoinRequests service =
      new ProjectJoinRequests(rows, projects, users, invitations);

  @Test
  void discoverOnlyReturnsDirectoryProjectionForCurrentActor() {
    var entry = new SharedProjectDto("p", "目录", "可申请", true);
    when(rows.discover("u")).thenReturn(List.of(entry));
    assertThat(service.discover("u")).containsExactly(entry);
    verify(users).requireActiveUser("u");
  }

  @Test
  void replayingAnApplicationOrApplyingAfterAnInvitationIsIdempotent() {
    when(rows.lockOpen("p")).thenReturn("p");
    when(rows.request(anyString(), eq("p"), eq("u"))).thenReturn(1, 0);
    service.request("u", "p");
    service.request("u", "p");
    verify(rows, times(2)).request(anyString(), eq("p"), eq("u"));
    verifyNoInteractions(invitations);
  }

  @Test
  void closedWorkspaceRejectsBothSubmissionAndApproval() {
    assertThatThrownBy(() -> service.request("u", "p")).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> service.decide("a", "p", "r", true)).isInstanceOf(BizException.class);
    verify(rows, never()).request(anyString(), anyString(), anyString());
    verifyNoInteractions(invitations);
  }

  @Test
  void memberCannotApplyAndOrdinaryUserCannotListOrReview() {
    when(rows.lockOpen("p")).thenReturn("p");
    when(projects.isProjectMember("p", "u")).thenReturn(true);
    assertThatThrownBy(() -> service.request("u", "p")).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> service.pending("u", "p")).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> service.decide("u", "p", "r", false)).isInstanceOf(BizException.class);
    verify(rows, never()).pending(anyString());
    verify(rows, never()).applicant(anyString(), anyString());
    verifyNoInteractions(invitations);
  }

  private void openRequest() {
    when(rows.lockOpen("p")).thenReturn("p");
    when(projects.hasProjectAdminRole("p", "a")).thenReturn(true);
    when(rows.applicant("p", "r")).thenReturn("u", (String) null);
  }

  @Test
  void approvingOnceOnlyInvitesAndStaleApprovalIsRejected() {
    openRequest();
    when(rows.decide("p", "r", "APPROVED", "a")).thenReturn(1);
    service.decide("a", "p", "r", true);
    assertThatThrownBy(() -> service.decide("a", "p", "r", true)).isInstanceOf(BizException.class);
    verify(invitations).invite("a", "p", "u");
    verify(projects, times(2)).hasProjectAdminRole("p", "a");
    verify(projects).isProjectMember("p", "u");
    verifyNoMoreInteractions(projects);
  }

  @Test
  void declineNeverInvites() {
    openRequest();
    when(rows.decide("p", "r", "DECLINED", "a")).thenReturn(1);
    service.decide("a", "p", "r", false);
    verifyNoInteractions(invitations);
  }

  @Test
  void staleUpdateNeverInvites() {
    openRequest();
    assertThatThrownBy(() -> service.decide("a", "p", "r", true)).isInstanceOf(BizException.class);
    verifyNoInteractions(invitations);
  }
}
