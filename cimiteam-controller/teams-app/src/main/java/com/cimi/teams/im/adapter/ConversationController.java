package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.ConversationMemberDto;
import com.cimi.teams.im.api.CreateTeamChannelCommand;
import com.cimi.teams.im.api.UnreadSummaryDto;
import com.cimi.teams.im.application.ImConversationService;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会话管理 REST 控制器（{@code phase1-api.md §6}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class ConversationController {

  private final ImConversationService conversationService;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造会话管理控制器。
   *
   * @param conversationService 会话应用服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public ConversationController(
      ImConversationService conversationService, CurrentUserResolver currentUserResolver) {
    this.conversationService =
        Objects.requireNonNull(conversationService, "conversationService must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 查询我的会话列表（IM-003）。
   *
   * @param teamId 可选团队过滤
   * @param type 可选会话类型过滤
   * @param status 可选会话状态过滤（{@code ACTIVE/ARCHIVED}）
   * @return 会话列表
   */
  @GetMapping("/conversations")
  public ApiResponse<List<ConversationDto>> listMyConversations(
      @RequestParam(name = "teamId", required = false) String teamId,
      @RequestParam(name = "type", required = false) String type,
      @RequestParam(name = "status", required = false) String status) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        conversationService.listMyConversations(principal.userId(), teamId, type, status));
  }

  /**
   * 查询全部会话未读汇总（IM-032，99 上限规则）。
   *
   * @return 全局未读汇总
   */
  @GetMapping("/conversations/unread-summary")
  public ApiResponse<UnreadSummaryDto> getUnreadSummary() {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(conversationService.getUnreadSummary(principal.userId()));
  }

  /**
   * 查询会话详情（IM-004）。
   *
   * @param id 会话 ID
   * @return 会话详情
   */
  @GetMapping("/conversations/{id}")
  public ApiResponse<ConversationDto> getConversation(@PathVariable("id") String id) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(conversationService.getConversationDetail(id, principal.userId()));
  }

  /**
   * 在团队下新建主题群组（IM-001）。
   *
   * @param teamId 团队 ID
   * @param request 新建群组请求体
   * @return 新建会话 DTO
   */
  @PostMapping("/teams/{teamId}/conversations")
  public ApiResponse<ConversationDto> createTeamConversation(
      @PathVariable("teamId") String teamId,
      @Valid @RequestBody CreateConversationRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        conversationService.createTeamChannel(
            new CreateTeamChannelCommand(
                teamId,
                null,
                request.name(),
                request.description(),
                false,
                request.historyVisibility(),
                request.memberIds(),
                principal.userId())));
  }

  /**
   * 重命名会话或修改描述（IM-005）。
   *
   * @param id 会话 ID
   * @param request 更新请求体
   * @return 更新后的会话 DTO
   */
  @PatchMapping("/conversations/{id}")
  public ApiResponse<ConversationDto> updateConversation(
      @PathVariable("id") String id, @Valid @RequestBody UpdateConversationRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        conversationService.updateConversation(
            id,
            request.name(),
            request.description(),
            request.expectedVersion(),
            principal.userId()));
  }

  /**
   * 切换会话响应模式与 {@code agentsCanRead}（IM-015 / R10）。
   *
   * @param id 会话 ID
   * @param request 响应模式切换请求体
   * @return 更新后的会话 DTO
   */
  @PatchMapping("/conversations/{id}/response-mode")
  public ApiResponse<ConversationDto> updateResponseMode(
      @PathVariable("id") String id, @Valid @RequestBody UpdateResponseModeRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        conversationService.updateResponseMode(
            id,
            request.responseMode(),
            request.agentsCanRead(),
            request.expectedVersion(),
            principal.userId()));
  }

  /**
   * 归档会话（只读，IM-010 / R14）。
   *
   * @param id 会话 ID
   * @return 归档后的会话 DTO
   */
  @PostMapping("/conversations/{id}:archive")
  public ApiResponse<ConversationDto> archiveConversation(@PathVariable("id") String id) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(conversationService.archiveConversation(id, principal.userId()));
  }

  /**
   * 取消归档会话（IM-011 / R14）。
   *
   * @param id 会话 ID
   * @return 恢复活跃后的会话 DTO
   */
  @PostMapping("/conversations/{id}:unarchive")
  public ApiResponse<ConversationDto> unarchiveConversation(@PathVariable("id") String id) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(conversationService.unarchiveConversation(id, principal.userId()));
  }

  /**
   * 查询会话成员列表（含 {@code joinedSeq}，IM-007 / R11）。
   *
   * @param id 会话 ID
   * @return 成员列表
   */
  @GetMapping("/conversations/{id}/members")
  public ApiResponse<List<ConversationMemberDto>> listMembers(@PathVariable("id") String id) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(conversationService.listMembers(id, principal.userId()));
  }

  /**
   * 添加会话成员（IM-008 / R14）。
   *
   * @param id 会话 ID
   * @param request 添加成员请求体
   * @return 添加后的成员列表
   */
  @PostMapping("/conversations/{id}/members")
  public ApiResponse<List<ConversationMemberDto>> addMembers(
      @PathVariable("id") String id, @Valid @RequestBody AddMembersRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        conversationService.addMembers(id, request.memberIds(), principal.userId()));
  }

  /**
   * 移除会话成员并立即推送 KICK（IM-008 / IM-044）。
   *
   * @param id 会话 ID
   * @param memberId 团队成员 ID
   * @return 空响应
   */
  @DeleteMapping("/conversations/{id}/members/{memberId}")
  public ApiResponse<Void> removeMember(
      @PathVariable("id") String id, @PathVariable("memberId") String memberId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    conversationService.removeMember(id, memberId, principal.userId());
    return ApiResponse.ok();
  }

  /**
   * 上报会话已读序号（IM-032 / R9）。
   *
   * @param id 会话 ID
   * @param request 已读上报请求体
   * @return 钳位后的最新已读序号
   */
  @PostMapping("/conversations/{id}:read")
  public ApiResponse<Map<String, Object>> markRead(
      @PathVariable("id") String id, @Valid @RequestBody MarkReadRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    long lastReadSeq = conversationService.markRead(id, principal.userId(), request.seq(), null);
    return ApiResponse.ok(Map.of("conversationId", id, "lastReadSeq", lastReadSeq));
  }

  /** 新建主题群组请求体。 */
  public record CreateConversationRequest(
      @NotBlank String name,
      String description,
      String historyVisibility,
      List<String> memberIds) {}

  /** 修改会话名称与描述请求体。 */
  public record UpdateConversationRequest(
      String name, String description, Integer expectedVersion) {}

  /** 切换响应模式与 {@code agentsCanRead} 请求体。 */
  public record UpdateResponseModeRequest(
      String responseMode, Boolean agentsCanRead, Integer expectedVersion) {}

  /** 添加会话成员请求体。 */
  public record AddMembersRequest(@NotNull List<String> memberIds) {}

  /** 上报已读序号请求体。 */
  public record MarkReadRequest(@NotNull Long seq) {}
}
