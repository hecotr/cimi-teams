package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.api.LinkMessageToTaskCommand;
import com.cimi.teams.im.api.MentionInput;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessageMentionDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.MessageTaskLinkDto;
import com.cimi.teams.im.api.StreamSnapshotDto;
import com.cimi.teams.im.application.ImConversationService;
import com.cimi.teams.im.application.ImMessageService;
import com.cimi.teams.im.application.ImStreamService;
import com.cimi.teams.im.infrastructure.ConversationEntity;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 消息、撤回、任务关联与流式快照 REST 控制器（{@code phase1-api.md §7 & §17.4}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class MessageController {

  private final ImMessageService messageService;
  private final ImConversationService conversationService;
  private final ImStreamService streamService;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造消息管理控制器。
   *
   * @param messageService 消息应用服务
   * @param conversationService 会话应用服务
   * @param streamService 流式草稿服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public MessageController(
      ImMessageService messageService,
      ImConversationService conversationService,
      ImStreamService streamService,
      CurrentUserResolver currentUserResolver) {
    this.messageService = Objects.requireNonNull(messageService, "messageService must not be null");
    this.conversationService =
        Objects.requireNonNull(conversationService, "conversationService must not be null");
    this.streamService = Objects.requireNonNull(streamService, "streamService must not be null");
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 发送消息（IM-020~023 / R3 / R8 / R9 / R10）。
   *
   * @param id 会话 ID
   * @param request 发送消息请求体
   * @return 落库后的消息 DTO
   */
  @PostMapping("/conversations/{id}/messages")
  public ApiResponse<MessageDto> sendMessage(
      @PathVariable("id") String id, @Valid @RequestBody SendMessageRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        messageService.sendHumanMessage(
            id,
            principal.userId(),
            request.clientMsgId(),
            request.type(),
            request.interactionMode(),
            request.content(),
            request.mentions(),
            request.replyToMessageId(),
            request.contextRefs()));
  }

  /**
   * 拉取会话历史或断线补齐消息（IM-026 / IM-028 / R2）。
   *
   * @param id 会话 ID
   * @param afterSeq 增量起始序号（不含）
   * @param beforeSeq 向上翻页序号（不含）
   * @param limit 单页条数（默认 50，最大 200）
   * @return 消息分页结果
   */
  @GetMapping("/conversations/{id}/messages")
  public ApiResponse<MessagePageDto> listMessages(
      @PathVariable("id") String id,
      @RequestParam(name = "afterSeq", required = false) Long afterSeq,
      @RequestParam(name = "beforeSeq", required = false) Long beforeSeq,
      @RequestParam(name = "limit", required = false) Integer limit) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        messageService.listMessages(id, principal.userId(), afterSeq, beforeSeq, limit));
  }

  /**
   * 查询单条消息详情（IM-026）。
   *
   * @param id 会话 ID
   * @param messageId 消息 ID
   * @return 消息 DTO
   */
  @GetMapping("/conversations/{id}/messages/{messageId}")
  public ApiResponse<MessageDto> getMessage(
      @PathVariable("id") String id, @PathVariable("messageId") String messageId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(messageService.getMessage(id, messageId, principal.userId()));
  }

  /**
   * 以某条消息为中心拉取上下文消息（SR-004）。
   *
   * @param id 会话 ID
   * @param seq 中心序号
   * @param before 向前条数（默认 20）
   * @param after 向后条数（默认 20）
   * @return 上下文消息列表
   */
  @GetMapping("/conversations/{id}/messages:around")
  public ApiResponse<List<MessageDto>> listMessagesAround(
      @PathVariable("id") String id,
      @RequestParam("seq") long seq,
      @RequestParam(name = "before", defaultValue = "20") int before,
      @RequestParam(name = "after", defaultValue = "20") int after) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        messageService.listMessagesAround(id, seq, before, after, principal.userId()));
  }

  /**
   * 撤回消息（IM-030 / R4）。
   *
   * @param messageId 被撤回消息 ID
   * @return 撤回后的原消息 DTO
   */
  @PostMapping("/messages/{messageId}:recall")
  public ApiResponse<MessageDto> recallMessage(@PathVariable("messageId") String messageId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    boolean adminBypass = principal.hasRole("SUPER_ADMIN");
    return ApiResponse.ok(messageService.recallMessage(messageId, principal.userId(), adminBypass));
  }

  /**
   * 将选定消息关联到已有任务（TK-013 / R12）。
   *
   * @param request 关联请求体
   * @return 创建的关联记录列表
   */
  @PostMapping("/messages:linkTask")
  public ApiResponse<List<MessageTaskLinkDto>> linkMessagesToTask(
      @Valid @RequestBody LinkMessagesToTaskRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    ConversationEntity conv = conversationService.requireConversation(request.conversationId());
    conversationService.requireActiveMemberByUser(conv.getId(), principal.userId());

    List<MessageTaskLinkDto> results = new ArrayList<>(request.messageIds().size());
    for (String msgId : request.messageIds()) {
      results.add(
          messageService.linkMessageToTask(
              new LinkMessageToTaskCommand(
                  msgId,
                  request.conversationId(),
                  request.taskId(),
                  "RELATED",
                  request.fileIds())));
    }
    return ApiResponse.ok(results);
  }

  /**
   * 跨会话查询「@我」的消息提及列表（PW-004 / R8）。
   *
   * @param unreadOnly 是否仅返回未读
   * @param limit 条数上限
   * @return 提及列表
   */
  @GetMapping("/me/mentions")
  public ApiResponse<List<MessageMentionDto>> listMyMentions(
      @RequestParam(name = "unreadOnly", defaultValue = "false") boolean unreadOnly,
      @RequestParam(name = "limit", required = false) Integer limit) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(messageService.listMyMentions(principal.userId(), unreadOnly, limit));
  }

  /**
   * 按 Activation ID 获取流式草稿完整快照（R5 / R6）。
   *
   * @param activationId Activation ID
   * @return 草稿快照 DTO
   */
  @GetMapping("/activations/{activationId}/stream-snapshot")
  public ApiResponse<StreamSnapshotDto> getStreamSnapshot(
      @PathVariable("activationId") String activationId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    StreamSnapshotDto snapshot =
        streamService
            .getStreamSnapshot(activationId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "流式草稿快照不存在"));
    conversationService.requireActiveMemberByUser(snapshot.conversationId(), principal.userId());
    return ApiResponse.ok(snapshot);
  }

  /** 发送消息请求体。 */
  public record SendMessageRequest(
      @NotBlank String clientMsgId,
      @NotBlank String type,
      String interactionMode,
      @NotNull Map<String, Object> content,
      List<MentionInput> mentions,
      String replyToMessageId,
      Map<String, Object> contextRefs) {}

  /** 选定消息关联已有任务请求体。 */
  public record LinkMessagesToTaskRequest(
      @NotBlank String conversationId,
      @NotEmpty List<String> messageIds,
      List<String> fileIds,
      @NotBlank String taskId) {}
}
