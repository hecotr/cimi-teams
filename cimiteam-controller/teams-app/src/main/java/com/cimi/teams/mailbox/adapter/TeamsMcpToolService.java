package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.grant.api.ResourceAccess;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MentionInput;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.ParticipationMode;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.McpActiveActivationDto;
import com.cimi.teams.mailbox.domain.MailboxDomainRules;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.task.api.CreateSubtaskCommand;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.workspace.api.PublishArtifactCommand;
import com.cimi.teams.workspace.api.PublishArtifactResultDto;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

/**
 * Spring AI MCP Server 工具集（{@code read_messages} / {@code post_message} / {@code create_subtask} /
 * {@code claim_task} / {@code publish_artifact}）。
 *
 * <p>所有工具统一执行 R24 鉴权：校验成员会话短期凭证有效、存在进行中的 Activation，且 {@code mb_lease.holder_worker_id =
 * credential_worker_id}，否则抛出 {@code MCP_4031}；{@code read_messages} 返回 {@code nextSeq} 与 {@code
 * messageId}（R3）；{@code post_message} 支持可选 {@code clientMsgId} 与 {@code
 * turn:{activationId}:{conversationId}:{hash}} 自动去重（R3）并传播 {@code chain_depth + 1}（R25）。
 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class TeamsMcpToolService {

  private static final int DEFAULT_READ_LIMIT = 50;
  private static final int MAX_READ_LIMIT = 100;

  private final ResourceAccess access;
  private final MailboxFacade mailboxFacade;
  private final ImFacade imFacade;
  private final TaskFacade taskFacade;
  private final WorkspaceFacade workspaceFacade;

  /**
   * 构造 MCP 工具服务。
   *
   * @param mailboxFacade Mailbox 门面服务
   * @param imFacade IM 门面服务
   * @param taskFacade 任务门面服务
   * @param workspaceFacade Workspace 门面服务
   */
  public TeamsMcpToolService(
      MailboxFacade mailboxFacade,
      ImFacade imFacade,
      TaskFacade taskFacade,
      WorkspaceFacade workspaceFacade,
      ResourceAccess access) {
    this.access = access;
    this.mailboxFacade = mailboxFacade;
    this.imFacade = imFacade;
    this.taskFacade = taskFacade;
    this.workspaceFacade = workspaceFacade;
  }

  /**
   * 读取会话增量消息（返回 {@code messages}（含 {@code messageId}）、{@code nextSeq}、{@code hasMore}，R3）。
   *
   * @param authorization Bearer 凭证（R24）
   * @param conversationId 可选目标会话 ID（为空时默认当前 Activation 关联会话）
   * @param afterSeq 起始序号（不含，默认 0）
   * @param limit 单页条数上限（默认 50，最大 100）
   * @return 结构化消息列表、{@code nextSeq} 与 {@code hasMore}
   */
  @Tool(
      name = "read_messages",
      description =
          "按 afterSeq 增量读取当前或指定会话中对 Agent 可见的消息，返回 messages(含 messageId)、nextSeq 与 hasMore")
  public Map<String, Object> readMessages(
      @ToolParam(description = "成员会话 MCP Authorization Bearer 凭证") String authorization,
      @ToolParam(description = "可选会话 ID，为空默认当前 Activation 所属会话", required = false)
          String conversationId,
      @ToolParam(description = "起始序号（不含），默认 0", required = false) Long afterSeq,
      @ToolParam(description = "返回条数上限（最大 100）", required = false) Integer limit) {
    McpActiveActivationDto ctx = authenticate(authorization);
    String targetConversationId = resolveConversationId(conversationId, ctx);
    if (ParticipationMode.parse(ctx.participationMode()).readOnly()
        && !targetConversationId.equals(ctx.conversationId()))
      throw new BizException(CommonErrorCode.COMMON_4030, "咨询与评审仅可读取当前会话");
    long effectiveAfterSeq =
        Math.max(
            afterSeq == null ? 0L : afterSeq,
            imFacade.agentHistoryAfter(targetConversationId, ctx.teamMemberId()));
    int effectiveLimit =
        limit == null || limit <= 0 ? DEFAULT_READ_LIMIT : Math.min(limit, MAX_READ_LIMIT);

    MessagePageDto page =
        imFacade.readMessagesAfterSeq(
            targetConversationId, effectiveAfterSeq, effectiveLimit, true);
    List<Map<String, Object>> messages = new ArrayList<>();
    for (MessageDto msg : page.items()) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("messageId", msg.id());
      item.put("seq", msg.seq());
      item.put("senderMemberId", msg.senderMemberId());
      item.put("senderType", msg.senderType());
      item.put("text", msg.contentText());
      item.put("createdAt", msg.createTime() != null ? msg.createTime().toString() : null);
      messages.add(item);
    }

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("messages", messages);
    result.put("nextSeq", page.nextSeq() != null ? page.nextSeq() : effectiveAfterSeq);
    result.put("hasMore", page.hasMore());
    return result;
  }

  /**
   * 在会话中发言或 @ 其他成员（支持可选 {@code clientMsgId} 与 R3 自动去重，传播 R25 {@code chain_depth + 1}）。
   *
   * @param authorization Bearer 凭证（R24）
   * @param conversationId 可选目标会话 ID
   * @param markdown Markdown 正文
   * @param mentions 可选 @ 目标成员 ID 列表
   * @param replyToMessageId 可选回复引用消息 ID
   * @param clientMsgId 可选客户端幂等键（为空时按 {@code turn:{activationId}:{conversationId}:{hash}} 生成，R3）
   * @return {@code {messageId, seq}}
   */
  @Tool(
      name = "post_message",
      description = "在当前或指定会话中发送 Markdown 消息，支持可选 clientMsgId 去重并自动递增 chain_depth")
  public Map<String, Object> postMessage(
      @ToolParam(description = "成员会话 MCP Authorization Bearer 凭证") String authorization,
      @ToolParam(description = "可选会话 ID，为空默认当前 Activation 所属会话", required = false)
          String conversationId,
      @ToolParam(description = "消息 Markdown 正文") String markdown,
      @ToolParam(description = "可选 @ 提及的成员 ID 列表", required = false) List<String> mentions,
      @ToolParam(description = "可选回复引用的消息 ID", required = false) String replyToMessageId,
      @ToolParam(
              description = "可选幂等键，为空时由服务端按 turn:{activationId}:{conversationId}:{hash} 去重",
              required = false)
          String clientMsgId) {
    McpActiveActivationDto ctx = authenticate(authorization);
    String targetConversationId = resolveConversationId(conversationId, ctx);
    var mode = ParticipationMode.parse(ctx.participationMode());
    if (mode.readOnly()
        && (!targetConversationId.equals(ctx.conversationId())
            || (mentions != null && !mentions.isEmpty()))) {
      throw new BizException(CommonErrorCode.COMMON_4030, "咨询与评审只能在原会话答复");
    }
    if (markdown == null || markdown.isBlank()) {
      throw new BizException(TeamsErrorCode.IM_4222, "消息内容不能为空");
    }

    String effectiveClientMsgId =
        (clientMsgId != null && !clientMsgId.isBlank())
            ? clientMsgId.trim()
            : MailboxDomainRules.buildMcpPostMessageDedupKey(
                ctx.activationId(), targetConversationId, markdown);

    List<MentionInput> mentionInputs = new ArrayList<>();
    if (mentions != null) {
      for (String memberId : mentions) {
        if (memberId != null && !memberId.isBlank()) {
          mentionInputs.add(new MentionInput("MEMBER", memberId.trim()));
        }
      }
    }

    Map<String, Object> content = new LinkedHashMap<>();
    content.put("markdown", markdown);
    content.put("participationMode", mode.name());

    // R25: Agent 经 MCP 发起动作产生的后续消息/待办 chain_depth = activation.chain_depth + 1
    int nextChainDepth = MailboxDomainRules.nextChainDepth(ctx.chainDepth());

    MessageDto sent =
        imFacade.sendMessage(
            new SendMessageCommand(
                targetConversationId,
                effectiveClientMsgId,
                ctx.teamMemberId(),
                "AGENT",
                "MARKDOWN",
                "NORMAL",
                content,
                markdown,
                mentionInputs,
                replyToMessageId,
                null,
                "ACTIVATION",
                ctx.activationId(),
                nextChainDepth,
                ctx.activationId(),
                null,
                null,
                false));

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("messageId", sent.id());
    result.put("seq", sent.seq());
    return result;
  }

  /**
   * 在指定父任务（或当前默认任务）下创建子任务。
   *
   * @param authorization Bearer 凭证（R24）
   * @param parentTaskId 可选父任务 ID（为空时默认当前 Activation 关联任务）
   * @param title 子任务标题
   * @param description 可选子任务描述
   * @param assigneeMemberId 可选执行者成员 ID
   * @param acceptanceMode 可选验收模式（SELF / MANUAL）
   * @param priority 可选优先级
   * @param dependsOn 可选前置依赖任务 ID 列表
   * @return {@code {taskId}}
   */
  @Tool(name = "create_subtask", description = "在当前任务或指定父任务下拆分子任务")
  public Map<String, Object> createSubtask(
      @ToolParam(description = "成员会话 MCP Authorization Bearer 凭证") String authorization,
      @ToolParam(description = "可选父任务 ID，为空默认当前任务", required = false) String parentTaskId,
      @ToolParam(description = "子任务标题") String title,
      @ToolParam(description = "可选子任务描述", required = false) String description,
      @ToolParam(description = "可选初始执行者成员 ID", required = false) String assigneeMemberId,
      @ToolParam(description = "可选验收方式（SELF / MANUAL）", required = false) String acceptanceMode,
      @ToolParam(description = "可选优先级", required = false) String priority,
      @ToolParam(description = "可选前置依赖任务 ID 列表", required = false) List<String> dependsOn) {
    McpActiveActivationDto ctx = authenticate(authorization);
    String effectiveParentId =
        (parentTaskId != null && !parentTaskId.isBlank()) ? parentTaskId : ctx.taskId();
    if (effectiveParentId == null || effectiveParentId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "缺少父任务 ID");
    }
    ParticipationMode.parse(ctx.participationMode()).requireWrite();
    TaskDto created =
        taskFacade.createSubtask(
            effectiveParentId,
            new CreateSubtaskCommand(
                title,
                description,
                null,
                assigneeMemberId,
                null,
                acceptanceMode,
                priority,
                null,
                dependsOn,
                ctx.teamMemberId()));
    return Map.of("taskId", created.id());
  }

  /**
   * 以当前 Agent 成员身份原子认领待认领任务。
   *
   * @param authorization Bearer 凭证（R24）
   * @param taskId 任务 ID
   * @param expectedVersion 可选乐观锁版本号
   * @return {@code {taskId, version}}
   */
  @Tool(name = "claim_task", description = "以当前 Agent 成员身份并发认领指定任务")
  public Map<String, Object> claimTask(
      @ToolParam(description = "成员会话 MCP Authorization Bearer 凭证") String authorization,
      @ToolParam(description = "目标任务 ID") String taskId,
      @ToolParam(description = "可选乐观锁期望版本", required = false) Integer expectedVersion) {
    McpActiveActivationDto ctx = authenticate(authorization);
    ParticipationMode.parse(ctx.participationMode()).requireWrite();
    TaskDto claimed = taskFacade.claimTask(taskId, ctx.teamMemberId(), expectedVersion);
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("taskId", claimed.id());
    result.put("version", claimed.version());
    return result;
  }

  /**
   * 从 Task Workspace 发布正式产物版本（服务端按 {@code activationId + sourcePath} 幂等）。
   *
   * @param authorization Bearer 凭证（R24）
   * @param taskId 可选任务 ID（为空时默认当前任务）
   * @param sourcePath Workspace 内源文件路径
   * @param artifactName 产物名称
   * @param artifactId 可选已有产物 ID
   * @param note 可选版本说明
   * @param visibility 可选可见范围（TASK_MEMBERS / TEAM）
   * @return {@code {artifactId, versionId, versionNo}}
   */
  @Tool(name = "publish_artifact", description = "将 Workspace 中的文件发布为带版本号的正式任务产物")
  public Map<String, Object> publishArtifact(
      @ToolParam(description = "成员会话 MCP Authorization Bearer 凭证") String authorization,
      @ToolParam(description = "可选任务 ID，为空默认当前任务", required = false) String taskId,
      @ToolParam(description = "Workspace 内源文件的相对路径") String sourcePath,
      @ToolParam(description = "产物名称") String artifactName,
      @ToolParam(description = "可选已有产物 ID", required = false) String artifactId,
      @ToolParam(description = "可选版本说明", required = false) String note,
      @ToolParam(description = "可选可见范围（TASK_MEMBERS / TEAM）", required = false) String visibility) {
    McpActiveActivationDto ctx = authenticate(authorization);
    String effectiveTaskId = (taskId != null && !taskId.isBlank()) ? taskId : ctx.taskId();
    if (effectiveTaskId == null || effectiveTaskId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "缺少任务 ID");
    }
    ParticipationMode.parse(ctx.participationMode()).requireWrite();
    taskFacade
        .findTaskById(effectiveTaskId)
        .ifPresent(t -> ParticipationMode.parse(t.participationMode()).requireWrite());
    WorkspaceDto ws =
        workspaceFacade.ensureTaskWorkspace(ctx.teamId(), effectiveTaskId, ctx.teamMemberId());
    String idempotencyKey = "art:" + ctx.activationId() + ":" + sourcePath;
    PublishArtifactResultDto published =
        workspaceFacade.publishArtifactVersion(
            new PublishArtifactCommand(
                ctx.teamId(),
                effectiveTaskId,
                effectiveTaskId,
                ws.id(),
                sourcePath,
                artifactId,
                artifactName,
                null,
                note,
                visibility,
                ctx.teamMemberId(),
                ctx.activationId(),
                idempotencyKey));
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("artifactId", published.artifact().id());
    result.put("versionId", published.version().id());
    result.put("versionNo", published.version().versionNo());
    return result;
  }

  @Tool(name = "check_resource_access", description = "校验当前任务的资源权限，可请求团队所有者审批。结果不包含外部凭证。")
  public ResourceAccess.Decision resourceAccess(
      @ToolParam(description = "当前执行的 Bearer 凭证") String authorization,
      @ToolParam(description = "资源类型") String kind,
      @ToolParam(description = "资源标识") String resource,
      @ToolParam(description = "操作名称") String operation,
      @ToolParam(description = "缺少确认时是否申请审批") boolean request) {
    var ctx = authenticate(authorization);
    if (request || !"read".equals(operation))
      ParticipationMode.parse(ctx.participationMode()).requireWrite();
    return access.check(
        new ResourceAccess.Execution(
            ctx.teamId(),
            ctx.taskId(),
            ctx.teamMemberId(),
            ctx.memberSessionId(),
            ctx.activationId()),
        kind,
        resource,
        operation,
        request);
  }

  private McpActiveActivationDto authenticate(String authorization) {
    return mailboxFacade.validateMcpSessionAndGetActiveActivation(authorization);
  }

  private static String resolveConversationId(String requested, McpActiveActivationDto ctx) {
    if (requested != null && !requested.isBlank()) {
      return requested.trim();
    }
    if (ctx.conversationId() != null && !ctx.conversationId().isBlank()) {
      return ctx.conversationId();
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "未指定 conversationId 且当前 Activation 无默认会话");
  }
}
