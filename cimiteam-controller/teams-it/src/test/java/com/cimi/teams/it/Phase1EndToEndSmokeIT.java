package com.cimi.teams.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.TeamsApplication;
import com.cimi.teams.admin.api.AdminConfigFacade;
import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.agent.application.AgentApplicationService;
import com.cimi.teams.agent.application.CreateAgentProfileCommand;
import com.cimi.teams.approval.api.AcceptanceRecordDto;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.DecideTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.SubmitAcceptanceCommand;
import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.contracts.worker.v1.ActivationContext;
import com.cimi.teams.contracts.worker.v1.GetActivationContextRequest;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.Stage;
import com.cimi.teams.definition.application.TeamDesigns;
import com.cimi.teams.definition.application.TeamTemplates;
import com.cimi.teams.definition.application.WorkflowPublisher;
import com.cimi.teams.definition.application.WorkflowPublisher.Publish;
import com.cimi.teams.guard.api.GuardCheckCommand;
import com.cimi.teams.guard.api.GuardCheckResultDto;
import com.cimi.teams.guard.api.GuardEventDto;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.iam.api.SsoUserSyncCommand;
import com.cimi.teams.iam.api.UserSummaryDto;
import com.cimi.teams.iam.api.WsTicketIssueResult;
import com.cimi.teams.iam.application.IamApplicationService;
import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.CreateTeamChannelCommand;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MentionInput;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.im.api.UnreadSummaryDto;
import com.cimi.teams.im.application.ImConversationService;
import com.cimi.teams.mailbox.adapter.ContextGrpcService;
import com.cimi.teams.mailbox.api.ClaimBatchResultDto;
import com.cimi.teams.mailbox.api.CompleteTurnCommand;
import com.cimi.teams.mailbox.api.CompleteTurnResultDto;
import com.cimi.teams.mailbox.api.EnqueueMailboxItemCommand;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.MailboxItemDto;
import com.cimi.teams.mailbox.api.McpActiveActivationDto;
import com.cimi.teams.mailbox.api.PermissionDecisionQueryResultDto;
import com.cimi.teams.mailbox.api.PermissionRequestCommand;
import com.cimi.teams.mailbox.api.PermissionRequestResultDto;
import com.cimi.teams.mailbox.api.ReportAliveResultDto;
import com.cimi.teams.mailbox.application.ActivationSteering;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.RealtimeNotifications;
import com.cimi.teams.notification.api.SendNotificationCommand;
import com.cimi.teams.notification.application.ExternalNotifications;
import com.cimi.teams.notification.application.NotificationPreferences;
import com.cimi.teams.notification.application.NotificationPush;
import com.cimi.teams.notification.application.NotificationRelay;
import com.cimi.teams.notification.application.NotificationTemplates;
import com.cimi.teams.notification.application.NotificationTemplates.Change;
import com.cimi.teams.notification.domain.NotificationCategory;
import com.cimi.teams.notification.domain.NotifySettings;
import com.cimi.teams.ops.api.OpsFacade;
import com.cimi.teams.ops.api.OpsHealthSummaryDto;
import com.cimi.teams.ops.domain.PilotMetrics;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.org.application.AddTeamMemberItem;
import com.cimi.teams.org.application.CreateTeamCommand;
import com.cimi.teams.org.application.OrgApplicationService;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.project.application.CreateProjectCommand;
import com.cimi.teams.project.application.ProjectApplicationService;
import com.cimi.teams.query.api.PersonalWorkbenchDto;
import com.cimi.teams.query.api.TeamWorkbenchDto;
import com.cimi.teams.query.api.WorkbenchQueryFacade;
import com.cimi.teams.query.application.RecentVisits;
import com.cimi.teams.router.api.RouteDecisionDto;
import com.cimi.teams.router.api.RouteMessageCommand;
import com.cimi.teams.router.api.RouterFacade;
import com.cimi.teams.session.api.IssuedMcpCredentialDto;
import com.cimi.teams.session.api.McpCredentialPrincipalDto;
import com.cimi.teams.session.api.MemberSessionDto;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import com.cimi.teams.task.api.CreateSubtaskCommand;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.CreateTaskFromMessageCommand;
import com.cimi.teams.task.api.TaskDependencyDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.application.TaskStages;
import com.cimi.teams.task.application.TaskStages.Action;
import com.cimi.teams.workspace.api.ArtifactVersionDto;
import com.cimi.teams.workspace.api.PublishArtifactCommand;
import com.cimi.teams.workspace.api.PublishArtifactResultDto;
import com.cimi.teams.workspace.api.RegisterFileCommand;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import com.cimi.teams.workspace.api.WorkspaceFileDto;
import io.grpc.stub.StreamObserver;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 第一期 Java 侧端到端集成冒烟测试。
 *
 * <p>在真实 PostgreSQL 16 + Redis 7 + Kafka KRaft Testcontainers 环境下，贯穿 IAM、Project、Agent、Org、
 * Definition、IM、Router、Task、Session、Mailbox、Approval、Budget、Workspace、Guard、Query、Admin 与 Ops
 * 全部核心业务链路。
 */
@Testcontainers
// 在容器停止前关闭 Spring，Modulith 销毁时仍需查询 PostgreSQL。
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(
    classes = TeamsApplication.class,
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "teams.feishu.app-id=it-app",
      "teams.feishu.encrypt-key=test-only-secret",
      "teams.feishu.verification-token=it-token"
    })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Phase1EndToEndSmokeIT {

  @Container @ServiceConnection
  static PostgreSQLContainer postgres =
      new PostgreSQLContainer("postgres:16-alpine").withUrlParam("stringtype", "unspecified");

  @Container @ServiceConnection
  static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.9.1");

  @Container
  @ServiceConnection(name = "redis")
  static GenericContainer<?> redis =
      new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

  @Autowired com.cimi.teams.mailbox.adapter.ContextTools contextTools;
  @Autowired com.cimi.teams.search.application.GlobalSearch globalSearch;
  @Autowired com.cimi.teams.search.api.SearchFacade scopedSearch;
  @Autowired IamFacade iamFacade;
  @Autowired IamApplicationService iamService;
  @Autowired ProjectFacade projectFacade;
  @Autowired ProjectApplicationService projectService;
  @Autowired com.cimi.teams.project.application.PackMemberships memberships;
  @Autowired AgentFacade agentFacade;
  @Autowired AgentApplicationService agentService;
  @Autowired OrgFacade orgFacade;
  @Autowired OrgApplicationService orgService;
  @Autowired DefinitionFacade definitionFacade;
  @Autowired ImFacade imFacade;
  @Autowired ImConversationService imConversationService;
  @Autowired RouterFacade routerFacade;
  @Autowired TaskFacade taskFacade;
  @Autowired SessionFacade sessionFacade;
  @Autowired MailboxFacade mailboxFacade;
  @Autowired ApprovalFacade approvalFacade;
  @Autowired BudgetFacade budgetFacade;
  @Autowired WorkspaceFacade workspaceFacade;
  @Autowired GuardFacade guardFacade;
  @Autowired WorkbenchQueryFacade workbenchQueryFacade;
  @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
  @Autowired com.cimi.teams.mailbox.infrastructure.ActivationMapper activationCounts;
  @Autowired AdminConfigFacade adminConfigFacade;
  @Autowired OpsFacade opsFacade;

  // 跨场景共享的端到端测试上下文
  private String aliceUserId;
  private String bobUserId;
  private String projectId;
  private String leaderAgentDefId;
  private String devAgentDefId;
  private String teamId;
  private String aliceMemberId;
  private String bobMemberId;
  private String leaderAgentMemberId;
  private String devAgentMemberId;
  private String teamChannelId;
  private String teamSessionId;
  private String devMemberSessionId;
  private String mainTaskId;
  private String reportV1;
  private String reportV2;
  private String mainTaskWorkspaceId;

  @Test
  @Order(1)
  void scenario1_iamProjectAgentOrgAndDefaultDefinition() {
    // 1. 经 IamFacade 同步 2 名真人用户
    UserSummaryDto alice =
        iamFacade.syncUserFromSso(
            new SsoUserSyncCommand(
                "sso-alice-smoke",
                "alice.smoke",
                "Alice Smoke",
                "alice.smoke@cimi.test",
                "13800000001",
                null,
                "Platform",
                true));
    UserSummaryDto bob =
        iamFacade.syncUserFromSso(
            new SsoUserSyncCommand(
                "sso-bob-smoke",
                "bob.smoke",
                "Bob Smoke",
                "bob.smoke@cimi.test",
                "13800000002",
                null,
                "Platform",
                true));
    assertThat(alice.id()).isNotBlank();
    assertThat(bob.id()).isNotBlank();
    this.aliceUserId = alice.id();
    this.bobUserId = bob.id();

    // 签发并核销一次性 WS 票据，二次核销必须失败（WS_4011）
    WsTicketIssueResult ticketResult = iamService.issueWsTicket(aliceUserId);
    assertThat(ticketResult.ticket()).isNotBlank();
    assertThat(iamFacade.verifyAndConsumeWsTicket(ticketResult.ticket())).isEqualTo(aliceUserId);
    assertThatThrownBy(() -> iamFacade.verifyAndConsumeWsTicket(ticketResult.ticket()))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("WS_4011");

    // 2. 创建项目并添加 Bob 为项目成员
    ProjectSummaryDto project =
        projectService.createProject(
            aliceUserId, new CreateProjectCommand("SMOKE01", "一期冒烟测试项目", "端到端集成测试项目", "PACK01"));
    assertThat(project.id()).isNotBlank();
    this.projectId = project.id();

    var roster =
        new com.cimi.teams.project.application.PackMemberships.Snapshot(
            "PACK01", 1, List.of(bobUserId));
    assertThatThrownBy(() -> memberships.sync(projectId, roster, bobUserId))
        .isInstanceOf(BizException.class);
    assertThat(memberships.sync(projectId, roster, aliceUserId).added()).isOne();
    assertThat(memberships.sync(projectId, roster, aliceUserId).replayed()).isTrue();
    assertThat(
            memberships
                .sync(
                    projectId,
                    new com.cimi.teams.project.application.PackMemberships.Snapshot(
                        "PACK01", 2, List.of()),
                    aliceUserId)
                .removed())
        .isOne();
    assertThatThrownBy(() -> memberships.sync(projectId, roster, aliceUserId))
        .isInstanceOf(BizException.class);
    memberships.sync(
        projectId,
        new com.cimi.teams.project.application.PackMemberships.Snapshot(
            "PACK01", 3, List.of(bobUserId)),
        aliceUserId);
    projectService.updateMemberRole(projectId, bobUserId, "ADMIN", aliceUserId, false);
    projectService.updateMemberRole(projectId, bobUserId, "MEMBER", aliceUserId, false);
    assertThat(
            memberships
                .sync(
                    projectId,
                    new com.cimi.teams.project.application.PackMemberships.Snapshot(
                        "PACK01", 4, List.of()),
                    aliceUserId)
                .removed())
        .isZero();
    assertThat(projectFacade.requireActiveProject(projectId).code()).isEqualTo("SMOKE01");
    assertThat(projectFacade.isProjectMember(projectId, aliceUserId)).isTrue();
    assertThat(projectFacade.isProjectMember(projectId, bobUserId)).isTrue();

    // 3. 注册 2 个 OPENCODE_ACP Agent（其中 devAgent 配置 bash -> ask）
    AgentProfileDto leaderAgent =
        agentService.createProfile(
            new CreateAgentProfileCommand(
                "Leader Agent Smoke",
                "团队协调负责人 Agent",
                null,
                "OPENCODE_ACP",
                "claude-sonnet-4",
                "负责拆解任务并协调开发 Agent。",
                "{\"default\":\"allow\",\"rules\":[]}",
                "[]",
                null,
                true));
    AgentProfileDto devAgent =
        agentService.createProfile(
            new CreateAgentProfileCommand(
                "Dev Agent Smoke",
                "开发执行 Agent",
                null,
                "OPENCODE_ACP",
                "claude-sonnet-4",
                "负责编码与产出交付物。",
                "{\"default\":\"allow\",\"rules\":[{\"tool\":\"bash\",\"pattern\":\"*\",\"decision\":\"ask\"}]}",
                "[]",
                null,
                true));
    this.leaderAgentDefId = leaderAgent.id();
    this.devAgentDefId = devAgent.id();
    assertThat(agentFacade.findActiveProfile(leaderAgentDefId)).isPresent();
    assertThat(agentFacade.findActiveProfile(devAgentDefId)).isPresent();

    // 4. 创建团队、添加真人与 Agent 成员并设置 Leader
    TeamSummaryDto team =
        orgService.createTeam(
            aliceUserId,
            false,
            new CreateTeamCommand(projectId, "冒烟测试研发团队", "端到端冒烟团队", null, null));
    this.teamId = team.id();

    TeamMemberDto aliceMember = orgFacade.findHumanMember(teamId, aliceUserId).orElseThrow();
    this.aliceMemberId = aliceMember.id();

    List<TeamMemberDto> added =
        orgService.addMembers(
            teamId,
            aliceUserId,
            false,
            List.of(
                new AddTeamMemberItem("HUMAN", bobUserId, null, "Bob", "MEMBER", "需求评审与协作"),
                new AddTeamMemberItem(
                    "AGENT", null, leaderAgentDefId, "LeaderAgent", "MEMBER", "任务拆解与协调"),
                new AddTeamMemberItem(
                    "AGENT", null, devAgentDefId, "DevAgent", "MEMBER", "后端开发与交付")));
    assertThat(added).hasSize(3);

    this.bobMemberId =
        added.stream().filter(m -> bobUserId.equals(m.userId())).findFirst().orElseThrow().id();
    this.leaderAgentMemberId =
        added.stream()
            .filter(m -> leaderAgentDefId.equals(m.agentDefinitionId()))
            .findFirst()
            .orElseThrow()
            .id();
    this.devAgentMemberId =
        added.stream()
            .filter(m -> devAgentDefId.equals(m.agentDefinitionId()))
            .findFirst()
            .orElseThrow()
            .id();

    TeamMemberDto leader = orgService.setLeader(teamId, leaderAgentMemberId, aliceUserId, false);
    assertThat(leader.leader()).isTrue();
    assertThat(orgFacade.findLeaderMember(teamId))
        .isPresent()
        .get()
        .extracting(TeamMemberDto::id)
        .isEqualTo(leaderAgentMemberId);

    // 5. 验证 DefinitionFacade 返回生效默认协作定义
    CollabDefinitionDto effectiveDef = definitionFacade.getEffectiveDefinitionForTeam(teamId);
    assertThat(effectiveDef).isNotNull();
    assertThat(effectiveDef.definitionId()).isNotBlank();
    assertThat(effectiveDef.status()).isEqualTo("ACTIVE");
    assertThat(definitionFacade.getEffectiveGuardPolicy(teamId)).isNotNull();
  }

  @Test
  @Order(2)
  void scenario2_imGroupChatIdempotencyRecallTombstoneUnreadAndAsideFilter() {
    List<String> allMemberIds =
        List.of(aliceMemberId, bobMemberId, leaderAgentMemberId, devAgentMemberId);

    // 1. 先创建团队群组会话，再以真实 conversationId 确保协作会话存在
    ConversationDto channel =
        imFacade.createTeamChannel(
            new CreateTeamChannelCommand(
                teamId, null, "研发主群", "一期冒烟测试主群", false, "ALL", allMemberIds, aliceUserId));
    this.teamChannelId = channel.id();
    assertThat(channel.teamId()).isEqualTo(teamId);

    TeamSessionDto discussionSession =
        sessionFacade.ensureTeamSession(teamId, "DISCUSSION", teamChannelId, null);
    this.teamSessionId = discussionSession.id();

    // 创建辅助群组以验证跨会话 client_msg_id 冲突（COMMON_4092）
    ConversationDto secondChannel =
        imFacade.createTeamChannel(
            new CreateTeamChannelCommand(
                teamId,
                teamSessionId,
                "辅助讨论群",
                "用于幂等冲突校验",
                false,
                "ALL",
                allMemberIds,
                aliceUserId));

    // 2. 发送普通消息 + 幂等去重 + 跨会话复用抛 COMMON_4092
    String clientMsgId = "smoke-client-msg-001";
    MessageDto sent =
        imFacade.sendMessage(
            new SendMessageCommand(
                teamChannelId,
                clientMsgId,
                aliceMemberId,
                "HUMAN",
                "TEXT",
                "NORMAL",
                Map.of("text", "大家好，准备开始一期冒烟联调"),
                "大家好，准备开始一期冒烟联调",
                List.of(),
                null,
                null,
                "USER",
                null,
                0,
                null,
                null,
                null,
                false));
    imConversationService.acknowledgeDelivery(teamChannelId, bobUserId, sent.seq());
    assertThat(imConversationService.delivered(teamChannelId, bobUserId)).isEqualTo(sent.seq());
    assertThat(imConversationService.delivered(teamChannelId, aliceUserId)).isZero();
    assertThatThrownBy(
            () ->
                imConversationService.acknowledgeDelivery(teamChannelId, bobUserId, sent.seq() + 1))
        .isInstanceOf(BizException.class);
    MessageDto duplicate =
        imFacade.sendMessage(
            new SendMessageCommand(
                teamChannelId,
                clientMsgId,
                aliceMemberId,
                "HUMAN",
                "TEXT",
                "NORMAL",
                Map.of("text", "大家好，准备开始一期冒烟联调"),
                "大家好，准备开始一期冒烟联调",
                List.of(),
                null,
                null,
                "USER",
                null,
                0,
                null,
                null,
                null,
                false));
    assertThat(duplicate.id()).isEqualTo(sent.id());
    assertThat(duplicate.seq()).isEqualTo(sent.seq());

    assertThatThrownBy(
            () ->
                imFacade.sendMessage(
                    new SendMessageCommand(
                        secondChannel.id(),
                        clientMsgId,
                        aliceMemberId,
                        "HUMAN",
                        "TEXT",
                        "NORMAL",
                        Map.of("text", "跨会话复用同 client_msg_id"),
                        "跨会话复用同 client_msg_id",
                        List.of(),
                        null,
                        null,
                        "USER",
                        null,
                        0,
                        null,
                        null,
                        null,
                        false)))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("COMMON_4092");

    // 3. 撤回消息，验证同事务生成 SYSTEM/ASIDE 墓碑消息并推进 seq（R4）
    MessageDto recalled = imFacade.recallMessage(sent.id(), aliceUserId, false);
    assertThat(recalled.status()).isEqualTo("RECALLED");
    assertAudit("message.recall", sent.id(), aliceUserId);

    MessagePageDto pageAfterRecall = imFacade.readMessagesAfterSeq(teamChannelId, 0L, 50, false);
    assertThat(pageAfterRecall.lastSeq()).isGreaterThan(sent.seq());
    assertThat(pageAfterRecall.items())
        .anySatisfy(
            m -> {
              assertThat(m.senderType()).isEqualTo("SYSTEM");
              assertThat(m.interactionMode()).isEqualTo("ASIDE");
              assertThat(m.seq()).isGreaterThan(sent.seq());
            });

    // 4. 验证未读数（IM-032 99 上限规则接口可用）
    UnreadSummaryDto bobUnread = imConversationService.getUnreadSummary(bobUserId);
    assertThat(bobUnread.totalUnread()).isBetween(1, 99);
    ConversationDto bobView = imConversationService.getConversationDetail(teamChannelId, bobUserId);
    assertThat(bobView.unreadCount()).isBetween(1, 99);

    // 5. 发送 ASIDE 消息，验证 Agent 视角过滤且 RouterFacade 路由结果为 NONE
    MessageDto asideMsg =
        imFacade.sendMessage(
            new SendMessageCommand(
                teamChannelId,
                "smoke-aside-001",
                aliceMemberId,
                "HUMAN",
                "TEXT",
                "ASIDE",
                Map.of("text", "真人私下沟通，不唤醒 Agent"),
                "真人私下沟通，不唤醒 Agent",
                List.of(),
                null,
                null,
                "USER",
                null,
                0,
                null,
                null,
                null,
                false));
    assertThat(asideMsg.agentReadable()).isFalse();

    MessagePageDto agentViewPage = imFacade.readMessagesAfterSeq(teamChannelId, 0L, 50, true);
    assertThat(agentViewPage.items()).noneMatch(m -> asideMsg.id().equals(m.id()));

    RouteDecisionDto asideRoute =
        routerFacade.routeMessage(
            new RouteMessageCommand(
                teamChannelId,
                teamId,
                null,
                null,
                asideMsg.id(),
                aliceMemberId,
                "HUMAN",
                "ASIDE",
                "USER",
                false,
                List.of(),
                0,
                0));
    assertThat(asideRoute.action()).isEqualTo("NONE");
    assertThat(asideRoute.targetMemberIds()).isEmpty();
  }

  @Test
  @Order(3)
  void scenario3_messageToTaskDagCycleRejectionAndConcurrentClaim() {
    // 1. 发送讨论消息并经 TaskFacade.createTaskFromMessage 转为根任务（自动建任务会话与 Task Workspace）
    MessageDto discussionMsg =
        imFacade.sendMessage(
            new SendMessageCommand(
                teamChannelId,
                "smoke-discussion-task-001",
                aliceMemberId,
                "HUMAN",
                "TEXT",
                "NORMAL",
                Map.of("text", "请实现订单导出功能并产出技术报告"),
                "请实现订单导出功能并产出技术报告",
                List.of(),
                null,
                null,
                "USER",
                null,
                0,
                null,
                null,
                null,
                false));

    CreateTaskFromMessageCommand fromMsgCmd =
        new CreateTaskFromMessageCommand(
            teamChannelId,
            List.of(discussionMsg.id()),
            List.of(),
            new CreateTaskCommand(
                teamId,
                null,
                "实现订单导出功能",
                "从讨论消息转化的主任务",
                "产出报告并通过人工验收",
                aliceMemberId,
                leaderAgentMemberId,
                aliceMemberId,
                "MANUAL",
                "HIGH",
                LocalDateTime.now().plusDays(3),
                true,
                aliceUserId));

    TaskDto mainTask =
        taskFacade.createTaskFromMessage(fromMsgCmd, "idem-create-task-smoke-1", aliceUserId);
    assertThat(mainTask.id()).isNotBlank();
    assertThat(mainTask.conversationId()).isNotBlank();
    assertThat(mainTask.workspaceId()).isNotBlank();
    this.mainTaskId = mainTask.id();
    this.mainTaskWorkspaceId = mainTask.workspaceId();

    // 幂等重放返回同一主任务
    TaskDto replayed =
        taskFacade.createTaskFromMessage(fromMsgCmd, "idem-create-task-smoke-1", aliceUserId);
    assertThat(replayed.id()).isEqualTo(mainTask.id());

    // 2. 创建两个子任务，添加 A -> B 依赖成功，再添加 B -> A 成环依赖抛 TASK_4221
    TaskDto subtaskA =
        taskFacade.createSubtask(
            mainTaskId,
            new CreateSubtaskCommand(
                "子任务A：数据查询接口",
                "实现订单分页查询",
                "单测通过",
                null,
                aliceMemberId,
                "MANUAL",
                "HIGH",
                null,
                List.of(),
                aliceUserId));
    TaskDto subtaskB =
        taskFacade.createSubtask(
            mainTaskId,
            new CreateSubtaskCommand(
                "子任务B：CSV 导出服务",
                "基于查询接口导出 CSV",
                "导出文件校验通过",
                null,
                aliceMemberId,
                "MANUAL",
                "MEDIUM",
                null,
                List.of(),
                aliceUserId));

    // subtaskB 依赖 subtaskA（A -> B）
    TaskDependencyDto dep = taskFacade.addDependency(subtaskB.id(), subtaskA.id(), aliceUserId);
    assertThat(dep.downstreamTaskId()).isEqualTo(subtaskB.id());
    assertThat(dep.upstreamTaskId()).isEqualTo(subtaskA.id());

    // 反向添加依赖形成环（B -> A）必须抛 TASK_4221
    assertThatThrownBy(() -> taskFacade.addDependency(subtaskA.id(), subtaskB.id(), aliceUserId))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("TASK_4221");

    // 3. 同一子任务连续认领两次：第一次成功，第二次抛 TASK_4091
    TaskDto claimed = taskFacade.claimTask(subtaskA.id(), devAgentMemberId, null);
    assertThat(claimed.assigneeMemberId()).isEqualTo(devAgentMemberId);

    assertThatThrownBy(() -> taskFacade.claimTask(subtaskA.id(), leaderAgentMemberId, null))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("TASK_4091");
  }

  @Test
  @Order(4)
  void scenario4_agentCollaborationLoopFromRouterToArtifactAcceptance() {
    // 1. 人类在群聊中 @DevAgent 发消息 -> RouterFacade 决定唤醒
    MemberSessionDto devMemberSession =
        sessionFacade.ensureMemberSession(teamSessionId, devAgentMemberId);
    this.devMemberSessionId = devMemberSession.id();

    // 验证空批次 claimBatch 不占租约、不建 Activation（R16）
    ClaimBatchResultDto emptyClaim =
        mailboxFacade.claimBatch(devMemberSessionId, "worker-smoke-1", 10);
    assertThat(emptyClaim.activationId()).isNull();
    assertThat(emptyClaim.items()).isEmpty();

    MessageDto mentionMsg =
        imFacade.sendMessage(
            new SendMessageCommand(
                teamChannelId,
                "smoke-mention-dev-001",
                aliceMemberId,
                "HUMAN",
                "TEXT",
                "NORMAL",
                Map.of("text", "@DevAgent 请执行构建并产出版本报告"),
                "@DevAgent 请执行构建并产出版本报告",
                List.of(new MentionInput("MEMBER", devAgentMemberId)),
                null,
                null,
                "USER",
                null,
                0,
                null,
                null,
                null,
                false));

    RouteDecisionDto routeDecision =
        routerFacade.routeMessage(
            new RouteMessageCommand(
                teamChannelId,
                teamId,
                teamSessionId,
                null,
                mentionMsg.id(),
                aliceMemberId,
                "HUMAN",
                "NORMAL",
                "USER",
                true,
                mentionMsg.mentions(),
                0,
                0));
    assertThat(routeDecision.action()).isEqualTo("WAKE_AGENTS");
    assertThat(routeDecision.targetMemberIds()).contains(devAgentMemberId);

    // 2. 入队立即到期的待办并领取租约
    List<MailboxItemDto> enqueued =
        mailboxFacade.enqueueItems(
            List.of(
                new EnqueueMailboxItemCommand(
                    devMemberSessionId,
                    devAgentMemberId,
                    teamSessionId,
                    teamId,
                    "MENTION",
                    "MESSAGE",
                    mentionMsg.id(),
                    mainTaskId,
                    10,
                    "smoke-dedup-" + mentionMsg.id(),
                    true,
                    mentionMsg.id(),
                    0,
                    LocalDateTime.now().minusSeconds(1))));
    assertThat(enqueued).hasSize(1);

    ClaimBatchResultDto claimed =
        mailboxFacade.claimBatch(devMemberSessionId, "worker-smoke-1", 10);
    assertThat(claimed.activationId()).isNotBlank();
    assertThat(claimed.fencingToken()).isGreaterThanOrEqualTo(1L);
    assertThat(claimed.items()).hasSize(1);

    String activationId = claimed.activationId();
    long fencingToken = claimed.fencingToken();

    // 验证 fencing 校验生效：错误 token 续租抛 MB_4091
    assertThatThrownBy(
            () -> mailboxFacade.renewLease(devMemberSessionId, activationId, fencingToken + 99))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("MB_4091");

    // 3. 经 SessionFacade 签发 MCP 凭证并校验通过；换主/吊销后旧凭证失效（MCP_4031）
    IssuedMcpCredentialDto mcpCred =
        sessionFacade.issueMcpCredential(devMemberSessionId, "worker-smoke-1", Duration.ofHours(1));
    assertThat(mcpCred.rawToken()).isNotBlank();

    McpCredentialPrincipalDto principal =
        sessionFacade.validateMcpCredential(mcpCred.rawToken(), "worker-smoke-1");
    assertThat(principal.memberSessionId()).isEqualTo(devMemberSessionId);

    McpActiveActivationDto activeActivation =
        mailboxFacade.validateMcpSessionAndGetActiveActivation(mcpCred.rawToken());
    assertThat(activeActivation.activationId()).isEqualTo(activationId);

    assertThat(contextTools.search(mcpCred.rawToken(), "执行构建"))
        .anyMatch(hit -> hit.id().equals(mentionMsg.id()));
    assertThat(contextTools.search(mcpCred.rawToken(), "真人私下沟通")).isEmpty();
    var memory =
        shared.create(
            teamId,
            null,
            new com.cimi.teams.context.application.SharedContext.Entry(
                "构建知识", "统一使用构建脚本", null, null),
            aliceUserId);
    assertThat(contextTools.shared(mcpCred.rawToken()))
        .anyMatch(hit -> hit.id().equals(memory.id()));
    assertThat(contextTools.search(mcpCred.rawToken(), "构建知识"))
        .anyMatch(hit -> hit.id().equals(memory.id()));
    shared.remove(teamId, null, memory.id(), memory.version(), aliceUserId);
    assertThat(contextTools.search(mcpCred.rawToken(), "构建知识")).isEmpty();
    // 持有者不匹配抛 MCP_4031
    assertThatThrownBy(
            () -> sessionFacade.validateMcpCredential(mcpCred.rawToken(), "worker-other"))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("MCP_4031");

    // 换主吊销后旧凭证即刻失效（MCP_4031）
    boolean revoked =
        sessionFacade.revokeCredentialIfHolderChanged(devMemberSessionId, "worker-smoke-2");
    assertThat(revoked).isTrue();
    assertThatThrownBy(() -> contextTools.search(mcpCred.rawToken(), "构建"))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () -> sessionFacade.validateMcpCredential(mcpCred.rawToken(), "worker-smoke-1"))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("MCP_4031");

    // 4. 工具权限评估（bash -> ASK）触发 PERMISSION_APPROVAL 待办 -> 真人批准 -> 重复决定抛 TODO_4091
    var permissionCommand =
        new PermissionRequestCommand(
            activationId,
            fencingToken,
            "tool-call-bash-001",
            "bash",
            "运行 mvn test",
            "sha256:mvn-test",
            List.of("ALLOW_ONCE", "ALLOW_ALWAYS", "REJECT_ONCE", "REJECT_ALWAYS"),
            "bash:mvn*");
    PermissionRequestResultDto permResult = mailboxFacade.requestPermission(permissionCommand);
    assertThat(mailboxFacade.requestPermission(permissionCommand).todoId())
        .isEqualTo(permResult.todoId());
    assertThat(agentFacade.getDecisionByTodoId(permResult.todoId())).isPresent();
    assertThat(permResult.status()).isEqualTo("PENDING");
    assertThat(permResult.todoId()).isNotBlank();

    var approvePermission =
        new DecideTodoCommand(
            permResult.todoId(),
            aliceUserId,
            "ALLOW_ONCE",
            "允许执行单测命令",
            null,
            "WORKBENCH",
            null,
            false,
            null);
    long whileWaiting = activationCounts.countExecuting(teamId);
    new org.springframework.transaction.support.TransactionTemplate(transactionManager)
        .executeWithoutResult(
            tx -> {
              approvalFacade.decideTodo(approvePermission);
              tx.setRollbackOnly();
            });
    assertThat(
            mailboxFacade
                .getPermissionDecision(activationId, fencingToken, permResult.todoId())
                .status())
        .isEqualTo("PENDING");
    assertThat(activationCounts.countExecuting(teamId)).isEqualTo(whileWaiting);
    HumanTodoDto decidedPermTodo = approvalFacade.decideTodo(approvePermission);
    assertThat(activationCounts.countExecuting(teamId)).isEqualTo(whileWaiting + 1);
    assertThat(decidedPermTodo.status()).isEqualTo("DECIDED");

    PermissionDecisionQueryResultDto queriedPerm =
        mailboxFacade.getPermissionDecision(activationId, fencingToken, permResult.todoId());
    assertThat(queriedPerm.status()).isEqualTo("DECIDED");
    assertThat(queriedPerm.decision()).isEqualTo("ALLOW_ONCE");
    assertThatThrownBy(
            () ->
                mailboxFacade.requestPermission(
                    new PermissionRequestCommand(
                        activationId,
                        fencingToken,
                        "tool-call-bash-001",
                        "bash",
                        "变更参数",
                        "sha256:changed",
                        List.of("ALLOW_ONCE"),
                        "bash:mvn*")))
        .isInstanceOf(BizException.class);

    // 同一待办再次决定（群聊卡片与工作台双入口重复点击）必须抛 TODO_4091
    assertThatThrownBy(
            () ->
                approvalFacade.decideTodo(
                    new DecideTodoCommand(
                        permResult.todoId(),
                        aliceUserId,
                        "REJECT_ONCE",
                        "重复点击",
                        null,
                        "IM_CARD",
                        null,
                        false,
                        null)))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("TODO_4091");

    assertAudit("todo.decide", permResult.todoId(), aliceUserId);
    assertAudit(
        "permission.decide",
        database.queryForObject(
            "select id from agt_permission_decision where todo_id=?",
            String.class,
            permResult.todoId()),
        aliceUserId);
    var expiry =
        database.queryForObject(
            "select expires_at from mb_lease where activation_id=?",
            LocalDateTime.class,
            activationId);
    database.update(
        "update mb_lease set expires_at=? where activation_id=?",
        LocalDateTime.of(2000, 1, 1, 0, 0),
        activationId);
    try {
      assertThatThrownBy(
              () ->
                  mailboxFacade.reportActivationState(
                      activationId, fencingToken, 1, "SUBMITTED", null, null))
          .isInstanceOf(BizException.class);
      assertThatThrownBy(
              () ->
                  mailboxFacade.recordStreamProgress(
                      activationId,
                      fencingToken,
                      2,
                      claimed.draftId(),
                      claimed.attempt(),
                      "STREAM_TOOL",
                      null,
                      "expired",
                      "过期",
                      "bash",
                      "RUNNING",
                      null))
          .isInstanceOf(BizException.class);
    } finally {
      database.update(
          "update mb_lease set expires_at=? where activation_id=?", expiry, activationId);
    }
    assertThatThrownBy(
            () ->
                mailboxFacade.recordStreamProgress(
                    activationId,
                    fencingToken,
                    2,
                    claimed.draftId(),
                    claimed.attempt() + 1,
                    "STREAM_TOOL",
                    null,
                    "wrong-attempt",
                    "错误轮次",
                    "bash",
                    "RUNNING",
                    null))
        .isInstanceOf(BizException.class);
    mailboxFacade.reportActivationState(activationId, fencingToken, 1, "SUBMITTED", null, null);
    mailboxFacade.reportActivationState(activationId, fencingToken, 2, "RUNNING", null, null);
    mailboxFacade.reportActivationState(activationId, fencingToken, 1, "SUBMITTED", null, null);
    for (long seq : List.of(1L, 3L, 3L)) {
      mailboxFacade.recordStreamProgress(
          activationId,
          fencingToken,
          seq,
          claimed.draftId(),
          claimed.attempt(),
          "STREAM_TOOL",
          null,
          "tool-call-bash-001",
          "运行单测",
          "bash",
          seq == 1 ? "RUNNING" : "COMPLETED",
          null);
    }
    // 5. CompleteTurn CAS 幂等落盘、推进 consumed_seq、BudgetFacade 记入 active_exec_ms
    CompleteTurnCommand completeCmd =
        new CompleteTurnCommand(
            activationId,
            fencingToken,
            "SUCCEEDED",
            "END_TURN",
            "已完成构建并生成技术报告 v1。",
            false,
            null,
            null,
            500L,
            300L,
            120L,
            2500L,
            1200L,
            1300L,
            "claude-sonnet-4",
            mentionMsg.seq(),
            LocalDateTime.now(),
            claimed.draftId(),
            claimed.attempt(),
            null);
    CompleteTurnResultDto completeResult = mailboxFacade.completeTurn(completeCmd);
    assertThat(completeResult.deduplicated()).isFalse();
    assertThat(completeResult.finalMessageId()).isNotBlank();

    // 重复调用 CompleteTurn 验证非终态 CAS 幂等（R7）
    CompleteTurnResultDto dupCompleteResult = mailboxFacade.completeTurn(completeCmd);
    assertThat(dupCompleteResult.deduplicated()).isTrue();
    assertThat(dupCompleteResult.finalMessageId()).isEqualTo(completeResult.finalMessageId());

    var detail = mailboxFacade.getActivationDetail(activationId);
    assertThat(detail.permissionDecisions())
        .singleElement()
        .satisfies(
            summary -> {
              assertThat(summary)
                  .containsEntry("decision", "ALLOW_ONCE")
                  .containsEntry("decidedBy", aliceUserId)
                  .doesNotContainKeys("argsDigest", "patternHint");
            });
    assertThat(detail.timeline())
        .extracting(t -> t.status())
        .containsExactly("CLAIMED", "SUBMITTED", "RUNNING", "SUCCEEDED");
    assertThat(detail.toolCalls()).extracting(t -> t.get("seq")).containsExactly(1L, 3L);
    assertThat(detail.toolCalls())
        .extracting(t -> t.get("status"))
        .containsExactly("RUNNING", "COMPLETED");
    assertThatThrownBy(
            () ->
                mailboxFacade.recordStreamProgress(
                    activationId,
                    fencingToken,
                    4,
                    claimed.draftId(),
                    claimed.attempt(),
                    "STREAM_TOOL",
                    null,
                    "late",
                    "迟到",
                    "bash",
                    "RUNNING",
                    null))
        .isInstanceOf(BizException.class);
    assertThat(mailboxFacade.getActivationDetail(activationId).toolCalls()).hasSize(2);

    // Worker 确认批次并释放租约（R18: fencing_token + 1 并清空持有者）
    mailboxFacade.ackBatch(
        activationId,
        fencingToken,
        List.of(
            new com.cimi.teams.mailbox.api.ItemAckCommand(
                claimed.items().get(0).id(), "DONE", null)));

    MemberSessionDto afterTurnSession =
        sessionFacade.findMemberSessionById(devMemberSessionId).orElseThrow();
    assertThat(afterTurnSession.consumedSeq()).isGreaterThanOrEqualTo(mentionMsg.seq());

    assertThat(
            database.queryForObject(
                "select cached_tokens from bg_usage_ledger where activation_id=?",
                Long.class,
                activationId))
        .isEqualTo(120L);
    UsageSummaryDto teamUsage = budgetFacade.summarizeTeamUsage(teamId);
    assertThat(teamUsage.turnCount()).isGreaterThanOrEqualTo(1L);
    assertThat(teamUsage.totalActiveExecMs()).isGreaterThanOrEqualTo(1200L);

    // 6. 产物发布 v1 -> 验收驳回 v1 -> 发布 v2 -> 验收通过 v2
    WorkspaceFileDto fileV1 =
        workspaceFacade.registerFile(
            new RegisterFileCommand(
                mainTaskWorkspaceId,
                "docs/export-report.md",
                "fs-smoke-v1",
                "export-report.md",
                1024L,
                "text/markdown",
                "sha256-smoke-v1",
                "TASK",
                mainTaskId,
                aliceUserId));
    assertThat(fileV1.id()).isNotBlank();
    assertThat(
            database.queryForObject(
                "select count(*) from ev_event_store where team_id=? and type='file.changed' and aggregate_id=?",
                Integer.class,
                teamId,
                fileV1.id()))
        .isEqualTo(1);
    assertThat(
            database.queryForObject(
                "select count(*) from ev_event_store where team_id=? and type='task.activity'",
                Integer.class,
                teamId))
        .isPositive();

    PublishArtifactResultDto pubV1 =
        workspaceFacade.publishArtifactVersion(
            new PublishArtifactCommand(
                teamId,
                mainTaskId,
                mainTaskId,
                mainTaskWorkspaceId,
                "docs/export-report.md",
                null,
                "订单导出技术报告",
                "订单导出功能交付文档",
                "初版提交",
                "TEAM",
                devAgentMemberId,
                activationId,
                "idem-publish-v1"));
    assertThat(pubV1.version().versionNo()).isEqualTo(1);

    AcceptanceRecordDto accV1 =
        approvalFacade.submitAcceptance(
            new SubmitAcceptanceCommand(
                teamId,
                teamSessionId,
                mainTaskId,
                "实现订单导出功能",
                "MANUAL",
                "DELIVERY",
                1,
                List.of(pubV1.version().id()),
                devAgentMemberId,
                "请验收 v1",
                aliceUserId,
                aliceUserId,
                LocalDateTime.now().plusDays(1),
                aliceUserId));
    assertThat(accV1.todoId()).isNotBlank();

    // 驳回 v1
    approvalFacade.decideTodo(
        new DecideTodoCommand(
            accV1.todoId(),
            aliceUserId,
            "REJECT",
            "缺少性能压测章节，请补充",
            "DEV_REWORK",
            "WORKBENCH",
            null,
            false,
            null));

    // 发布 v2 并验收通过
    workspaceFacade.registerFile(
        new RegisterFileCommand(
            mainTaskWorkspaceId,
            "docs/export-report-v2.md",
            "fs-smoke-v2",
            "export-report-v2.md",
            2048L,
            "text/markdown",
            "sha256-smoke-v2",
            "TASK",
            mainTaskId,
            aliceUserId));
    PublishArtifactResultDto pubV2 =
        workspaceFacade.publishArtifactVersion(
            new PublishArtifactCommand(
                teamId,
                mainTaskId,
                mainTaskId,
                mainTaskWorkspaceId,
                "docs/export-report-v2.md",
                pubV1.artifact().id(),
                "订单导出技术报告",
                "订单导出功能交付文档",
                "补充压测章节",
                "TEAM",
                devAgentMemberId,
                activationId,
                "idem-publish-v2"));
    assertThat(pubV2.version().versionNo()).isEqualTo(2);
    reportV1 = pubV1.version().id();
    reportV2 = pubV2.version().id();
    assertThat(globalSearch.search(aliceUserId, "订单导出技术报告", 20))
        .anyMatch(
            h ->
                h.kind().equals("ARTIFACT")
                    && h.id().equals(pubV1.artifact().id())
                    && h.label().endsWith("v2"));

    AcceptanceRecordDto accV2 =
        approvalFacade.submitAcceptance(
            new SubmitAcceptanceCommand(
                teamId,
                teamSessionId,
                mainTaskId,
                "实现订单导出功能",
                "MANUAL",
                "DELIVERY",
                2,
                List.of(pubV2.version().id()),
                devAgentMemberId,
                "请验收 v2",
                aliceUserId,
                aliceUserId,
                LocalDateTime.now().plusDays(1),
                aliceUserId));
    approvalFacade.decideTodo(
        new DecideTodoCommand(
            accV2.todoId(),
            aliceUserId,
            "APPROVE",
            "内容完整，验收通过",
            null,
            "WORKBENCH",
            null,
            false,
            null));

    Optional<ArtifactVersionDto> v1After = workspaceFacade.getArtifactVersion(pubV1.version().id());
    Optional<ArtifactVersionDto> v2After = workspaceFacade.getArtifactVersion(pubV2.version().id());
    assertThat(v1After)
        .isPresent()
        .get()
        .extracting(ArtifactVersionDto::status)
        .isEqualTo("REJECTED");
    assertThat(v2After)
        .isPresent()
        .get()
        .extracting(ArtifactVersionDto::status)
        .isEqualTo("ACCEPTED");
  }

  @Test
  @Order(5)
  void scenario5_reliabilityGovernanceAndWorkbenchQueries() {
    // 1. 验证 mailbox-wake-scan 与 ReportAlive 对账（存活与失联两分支）
    int wakeCount = mailboxFacade.scanWakeableSessions(50);
    assertThat(wakeCount).isGreaterThanOrEqualTo(0);

    ReportAliveResultDto aliveResult =
        mailboxFacade.reconcileByReportAlive("worker-smoke-1", List.of());
    assertThat(aliveResult).isNotNull();
    assertThat(aliveResult.reconciledFailedCount()).isEqualTo(0);

    // 模拟 Worker 失联：入队并由 worker-lost 领取，但 ReportAlive 上报空列表 -> 触发失联回收
    mailboxFacade.enqueueItems(
        List.of(
            new EnqueueMailboxItemCommand(
                devMemberSessionId,
                devAgentMemberId,
                teamSessionId,
                teamId,
                "MENTION",
                "MESSAGE",
                "smoke-lost-trigger-001",
                mainTaskId,
                10,
                "smoke-lost-dedup-001",
                false,
                "smoke-lost-trigger-001",
                0,
                LocalDateTime.now().minusSeconds(1))));
    ClaimBatchResultDto lostClaim = mailboxFacade.claimBatch(devMemberSessionId, "worker-lost", 10);
    assertThat(lostClaim.activationId()).isNotBlank();

    ReportAliveResultDto lostReconcile =
        mailboxFacade.reconcileByReportAlive("worker-lost", List.of());
    assertThat(lostReconcile.reconciledFailedCount()).isGreaterThanOrEqualTo(1);

    // 失联回收后租约已释放，新入队一条立即到期的待办，验证 scanWakeableSessions 命中补发唤醒
    mailboxFacade.enqueueItems(
        List.of(
            new EnqueueMailboxItemCommand(
                devMemberSessionId,
                devAgentMemberId,
                teamSessionId,
                teamId,
                "MENTION",
                "MESSAGE",
                "smoke-wake-scan-trigger-001",
                mainTaskId,
                10,
                "smoke-wake-scan-dedup-001",
                false,
                "smoke-wake-scan-trigger-001",
                0,
                LocalDateTime.now().minusSeconds(1))));
    int wakeAfterLost = mailboxFacade.scanWakeableSessions(50);
    assertThat(wakeAfterLost).isGreaterThanOrEqualTo(1);

    // 2. 暂停任务并验证 isTaskPausedOrCancelled 与 GuardFacade 拒绝 chainDepth > 0 并记录 gd_guard_event
    taskFacade.pauseTask(mainTaskId, "等待业务确认", null, aliceUserId);
    assertThat(taskFacade.isTaskPausedOrCancelled(mainTaskId)).isTrue();

    GuardCheckResultDto guardResult =
        guardFacade.checkWakeupAdmission(
            new GuardCheckCommand(
                teamId,
                teamSessionId,
                teamChannelId,
                mainTaskId,
                "smoke-guard-msg-001",
                leaderAgentMemberId,
                List.of(devAgentMemberId),
                1,
                0));
    assertThat(guardResult.allowed()).isFalse();

    List<GuardEventDto> guardEvents = guardFacade.listGuardEvents(teamId, 20);
    assertThat(guardEvents).isNotEmpty();

    // 3. 验证个人工作台、团队工作台、预置系统配置与运维健康摘要
    PersonalWorkbenchDto personalWb =
        workbenchQueryFacade.getPersonalWorkbench(aliceUserId, List.of(projectId), List.of(teamId));
    assertThat(personalWb.userId()).isEqualTo(aliceUserId);
    assertThat(personalWb.projects()).isNotEmpty();
    assertThat(personalWb.teams()).isNotEmpty();

    TeamWorkbenchDto teamWb = workbenchQueryFacade.getTeamWorkbench(aliceUserId, teamId, false);
    assertThat(teamWb.teamId()).isEqualTo(teamId);
    assertThat(teamWb.totalTasks()).isGreaterThanOrEqualTo(3);
    assertThat(teamWb.pausedTasks()).isGreaterThanOrEqualTo(1);

    assertThat(adminConfigFacade.getIntConfig("mailbox.wake_scan.interval_ms", -1)).isEqualTo(1000);
    assertThat(adminConfigFacade.getIntConfig("worker.alive.interval_seconds", -1)).isEqualTo(10);

    OpsHealthSummaryDto health = opsFacade.getHealthSummary();
    assertThat(health).isNotNull();
    assertThat(health.status()).isNotBlank();
  }

  @Autowired WorkflowPublisher publisher;
  @Autowired TaskStages stages;

  @Test
  @Order(6)
  void phase2VersionIsolationAndGate() {
    var plan =
        List.of(
            new Stage("设计", true, false),
            new Stage("开发", false, true),
            new Stage("测试", true, false));
    var first = new Publish("测试流程" + teamId, 0, "设计后开发", plan);
    assertThatThrownBy(() -> publisher.publish(teamId, first, bobUserId))
        .isInstanceOf(BizException.class);
    var v1 = publisher.publish(teamId, first, aliceUserId);
    var old = createStagedTask("老任务");
    assertThatThrownBy(() -> publisher.publish(teamId, first, aliceUserId))
        .isInstanceOf(BizException.class);
    var v2 =
        publisher.publish(
            teamId, new Publish(first.name(), 1, "新版", plan.subList(1, 3)), aliceUserId);
    var fresh = createStagedTask("新任务");
    var history = publisher.history(teamId, aliceUserId);
    assertThat(history)
        .extracting(h -> h.versionId())
        .containsExactly(v2.versionId(), v1.versionId());
    assertThat(history.get(1).stages()).isEqualTo(plan);
    assertThat(
            database.queryForObject(
                "select count(*) from aud_audit_log where action='definition.publish' and team_id=?",
                Integer.class,
                teamId))
        .isEqualTo(2);
    assertThat(stages.read(old, aliceUserId).versionId()).isEqualTo(v1.versionId());
    assertThat(stages.read(fresh, aliceUserId).versionId()).isEqualTo(v2.versionId());
    assertThat(stages.read(fresh, aliceUserId).stage().name()).isEqualTo("开发");
    assertThatThrownBy(() -> stages.move(old, Action.ADVANCE, 0, aliceUserId))
        .isInstanceOf(BizException.class);

    assertThatThrownBy(() -> stages.board(teamId, "outside")).isInstanceOf(BizException.class);
    assertThat(stages.board(teamId, bobUserId))
        .filteredOn(r -> r.taskId().equals(old))
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.approvalSatisfied()).isFalse();
              assertThat(r.name()).isEqualTo("设计");
              assertThat(r.versionId()).isEqualTo(v1.versionId());
            });
    stages.move(old, Action.APPROVE, 0, aliceUserId);
    assertThat(stages.board(teamId, bobUserId))
        .filteredOn(r -> r.taskId().equals(old))
        .singleElement()
        .satisfies(r -> assertThat(r.approvalSatisfied()).isTrue());
    assertThatThrownBy(() -> stages.move(old, Action.ADVANCE, 0, aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(stages.move(old, Action.ADVANCE, 1, aliceUserId).stage().name()).isEqualTo("开发");
    assertThat(stages.move(old, Action.ROLLBACK, 2, aliceUserId).stage().name()).isEqualTo("设计");
    assertThatThrownBy(() -> stages.move(old, Action.ADVANCE, 3, aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(
            database.queryForObject(
                "select count(*) from aud_audit_log where resource_id=? and action like 'stage.%'",
                Integer.class, old))
        .isEqualTo(3);
  }

  private String createStagedTask(String title) {
    return taskFacade
        .createTask(
            new CreateTaskCommand(
                teamId,
                null,
                title,
                null,
                "完成",
                null,
                null,
                aliceMemberId,
                "MANUAL",
                "HIGH",
                null,
                false,
                aliceUserId))
        .id();
  }

  @Autowired com.cimi.teams.task.application.TaskApplicationService taskApplication;

  @Test
  @Order(7)
  void completionRequiresFinalApproval() {
    var task =
        taskFacade.createTask(
            new CreateTaskCommand(
                teamId,
                null,
                "自验收",
                null,
                "完成",
                aliceMemberId,
                aliceMemberId,
                null,
                "SELF",
                "HIGH",
                null,
                true,
                aliceUserId));
    var submit = new com.cimi.teams.task.api.SubmitTaskCommand(List.of(), "提交", null, aliceUserId);
    assertThat(task.status()).isEqualTo("IN_PROGRESS");
    assertThatThrownBy(() -> taskApplication.submitTask(task.id(), submit))
        .isInstanceOf(BizException.class);
    stages.move(task.id(), Action.ADVANCE, 0, aliceUserId);
    assertThatThrownBy(() -> taskApplication.submitTask(task.id(), submit))
        .isInstanceOf(BizException.class);
    stages.move(task.id(), Action.APPROVE, 1, aliceUserId);
    taskApplication.submitTask(task.id(), submit);
  }

  @Autowired com.cimi.teams.mailbox.application.ReviewSubscriptions reviews;
  @Autowired org.springframework.jdbc.core.JdbcTemplate database;

  @Test
  @Order(8)
  void reviewSubscriptionWakesOnceAndExpires() {
    var task =
        taskFacade.createTask(
            new CreateTaskCommand(
                teamId,
                null,
                "订阅验收",
                null,
                "验收",
                aliceMemberId,
                aliceMemberId,
                bobMemberId,
                "MANUAL",
                "HIGH",
                null,
                true,
                aliceUserId));
    var until = java.time.Instant.now().plusSeconds(600);
    assertThatThrownBy(() -> reviews.subscribe(task.id(), devAgentMemberId, until, bobUserId))
        .isInstanceOf(BizException.class);
    reviews.subscribe(task.id(), devAgentMemberId, until, aliceUserId);
    reviews.subscribe(task.id(), devAgentMemberId, until, aliceUserId);
    taskApplication.submitTask(
        task.id(),
        new com.cimi.teams.task.api.SubmitTaskCommand(
            List.of("artifact-v1"), "提交", null, aliceUserId));
    var event =
        com.cimi.teams.task.api.TaskStatusChangedEvent.of(
            task.id(),
            task.id(),
            teamId,
            task.conversationId(),
            "IN_PROGRESS",
            "IN_REVIEW",
            "重放",
            aliceUserId);
    reviews.onReview(event);
    assertThat(reviewCount(task.id())).isEqualTo(1);
    reviews.subscribe(task.id(), leaderAgentMemberId, until, aliceUserId);
    assertThat(reviewCount(task.id())).isEqualTo(2);
    reviews.subscribe(task.id(), leaderAgentMemberId, until, aliceUserId);
    reviews.onReview(event);
    assertThat(reviewCount(task.id())).isEqualTo(2);
    reviews.cancel(task.id(), leaderAgentMemberId, aliceUserId);
    assertThat(reviews.list(task.id(), aliceUserId)).hasSize(1);
  }

  private int reviewCount(String id) {
    return database.queryForObject(
        "select count(*) from mb_mailbox_item where task_id=? and trigger_type='REVIEW_REQUESTED'",
        Integer.class,
        id);
  }

  @Test
  @Order(9)
  void exitHookUsesPersistedFactsAndRecordsRejectedAttempt() {
    var invalid = new Stage("设计", false, false, "unknownVariable");
    assertThatThrownBy(
            () ->
                publisher.publish(
                    teamId, new Publish("测试流程" + teamId, 2, null, List.of(invalid)), aliceUserId))
        .isInstanceOf(BizException.class);
    var plan =
        List.of(
            new Stage("设计", false, false, "approved && openChildren == 0"),
            new Stage("开发", false, false));
    publisher.publish(teamId, new Publish("测试流程" + teamId, 2, null, plan), aliceUserId);
    String id = createStagedTask("门禁验证");
    assertThatThrownBy(() -> stages.move(id, Action.ADVANCE, 0, aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(stages.read(id, aliceUserId).progress().revision()).isZero();
    assertThat(
            database.queryForObject(
                "select result from tk_stage_hook_log where task_id=?", String.class, id))
        .isEqualTo("BLOCKED");
    stages.move(id, Action.APPROVE, 0, aliceUserId);
    stages.move(id, Action.ADVANCE, 1, aliceUserId);
    assertThat(
            database.queryForObject(
                "select count(*) from tk_stage_hook_log where task_id=? and result='PASSED'",
                Integer.class,
                id))
        .isEqualTo(1);
  }

  @Test
  @Order(10)
  void onlyOwnerMaySkipFailedHookForOneRevision() {
    String skip = createStagedTask("跳过失败门禁");
    assertThatThrownBy(() -> stages.skipHook(skip, 0, "例外", aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> stages.move(skip, Action.ADVANCE, 0, aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> stages.skipHook(skip, 0, "例外", bobUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> stages.skipHook(skip, 0, " ", aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(stages.skipHook(skip, 0, "人工复核", aliceUserId).progress().revision()).isEqualTo(1);
    assertThatThrownBy(() -> stages.skipHook(skip, 0, "重复", aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(
            database.queryForObject(
                "select reason from tk_stage_hook_log where task_id=? and result='SKIPPED'",
                String.class,
                skip))
        .isEqualTo("人工复核");
    assertThat(stages.board(teamId, bobUserId))
        .filteredOn(r -> r.taskId().equals(skip))
        .singleElement()
        .satisfies(r -> assertThat(r.exitHookResult()).isEqualTo("SKIPPED"));
    stages.move(skip, Action.ADVANCE, 1, aliceUserId);
    stages.move(skip, Action.ROLLBACK, 2, aliceUserId);
    assertThatThrownBy(() -> stages.move(skip, Action.ADVANCE, 3, aliceUserId))
        .isInstanceOf(BizException.class);
  }

  @Autowired com.cimi.teams.budget.application.TokenBudgets limits;

  @Test
  @Order(11)
  void taskBudgetBlocksBeforeLeaseAndRecoversAfterIncrease() {
    String id = createStagedTask("预算任务");
    var task = taskFacade.findTaskById(id).orElseThrow();
    var session = sessionFacade.ensureTeamSession(teamId, "TASK", task.conversationId(), id);
    var member = sessionFacade.ensureMemberSession(session.id(), devAgentMemberId);
    var item =
        new EnqueueMailboxItemCommand(
            member.id(),
            devAgentMemberId,
            session.id(),
            teamId,
            "TASK_ASSIGNED",
            "TASK",
            id,
            id,
            3,
            "budget:" + id,
            true,
            null,
            0,
            java.time.LocalDateTime.now().minusDays(1));
    // A stale assignment cannot consume a slot or create a budget request.
    var stale = mailboxFacade.enqueueItems(List.of(item)).get(0);
    assertThat(mailboxFacade.claimBatch(member.id(), "budget-worker", 1).isEmpty()).isTrue();
    assertThat(
            database.queryForObject(
                "select result_note from mb_mailbox_item where id=? and status='CANCELLED'",
                String.class,
                stale.id()))
        .isEqualTo("TASK_REASSIGNED");
    // Let the real assignment event produce the pending item for the budget checks below.
    taskFacade.assignTask(id, devAgentMemberId, task.version(), aliceUserId);
    assertThatThrownBy(() -> limits.set(teamId, id, 10, 0, bobUserId))
        .isInstanceOf(BizException.class);
    limits.set(teamId, id, 10, 0, aliceUserId);
    budgetFacade.recordUsage(
        new com.cimi.teams.budget.api.RecordUsageCommand(
            teamId,
            session.id(),
            id,
            id,
            devAgentMemberId,
            null,
            "TURN",
            "test",
            8,
            2,
            0L,
            100L,
            100L));
    assertThat(mailboxFacade.claimBatch(member.id(), "budget-worker", 1).isEmpty()).isTrue();
    assertThat(mailboxFacade.claimBatch(member.id(), "budget-worker", 1).isEmpty()).isTrue();
    var blocked = limits.read(teamId, id, aliceUserId);
    assertThat(blocked.used()).isEqualTo(10);
    assertThat(blocked.todoId()).isNotBlank();
    assertThat(
            database.queryForObject(
                "select count(*) from ap_human_todo where target_type='TOKEN_BUDGET' and task_id=?",
                Integer.class,
                id))
        .isEqualTo(1);
    assertThatThrownBy(() -> limits.set(teamId, id, 20, 0, aliceUserId))
        .isInstanceOf(BizException.class);
    limits.set(teamId, id, 20, 1, aliceUserId);
    assertThat(approvalFacade.findTodoById(blocked.todoId()).orElseThrow().decision())
        .isEqualTo("APPROVE");
    var running = mailboxFacade.claimBatch(member.id(), "budget-worker", 1);
    assertThat(running.isEmpty()).isFalse();
    var foreignTodo =
        database.queryForObject(
            "select todo_id from agt_permission_decision where todo_id is not null and activation_id<>? limit 1",
            String.class,
            running.activationId());
    assertThatThrownBy(
            () ->
                mailboxFacade.getPermissionDecision(
                    running.activationId(), running.fencingToken(), foreignTodo))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo(com.cimi.teams.platform.core.error.CommonErrorCode.COMMON_4040.code());
    var report =
        new com.cimi.teams.mailbox.application.WorkerProcesses.Report(
            "proc-a", running.activationId(), 6L, false);
    processes.report("other", List.of(report));
    assertThat(processes.list()).isEmpty();
    processes.report("budget-worker", List.of(report));
    assertThat(processes.list())
        .singleElement()
        .satisfies(p -> assertThat(p.session()).isEqualTo(member.id()));
    processes.stop("proc-a", "回收", aliceUserId);
    assertThat(processes.report("budget-worker", List.of(report))).containsExactly("proc-a");
    assertThat(
            processes.report(
                "budget-worker",
                List.of(
                    new com.cimi.teams.mailbox.application.WorkerProcesses.Report(
                        "proc-a", running.activationId(), 0, true))))
        .isEmpty();
    processes.report("budget-worker", List.of(report));
    assertThat(processes.list()).isEmpty();
    assertThat(recovery.run(aliceUserId)).isZero();
    database.update(
        "update mb_lease set expires_at=now()-interval '1 minute' where activation_id=?",
        running.activationId());
    assertThat(recovery.run(aliceUserId)).isEqualTo(1);
    assertThat(recovery.run(aliceUserId)).isZero();
    assertThat(
            database.queryForObject(
                "select status from mb_activation where id=?",
                String.class,
                running.activationId()))
        .isEqualTo("FAILED");
  }

  @Autowired com.cimi.teams.mailbox.application.WorkerProcesses processes;
  @Autowired com.cimi.teams.mailbox.application.LeaseRecovery recovery;
  @Autowired com.cimi.teams.context.application.SharedContext shared;

  @Test
  @Order(12)
  void sharedMemoryUsesVersionsAndScopedReferences() {
    var entry =
        new com.cimi.teams.context.application.SharedContext.Entry("订单约定", "以确认时间为准", null, null);
    assertThatThrownBy(() -> shared.create(teamId, null, entry, bobUserId))
        .isInstanceOf(BizException.class);
    var first = shared.create(teamId, null, entry, aliceUserId);
    assertThat(shared.list(teamId, null, bobUserId)).extracting(e -> e.id()).contains(first.id());
    var changed =
        shared.update(
            teamId,
            null,
            first.id(),
            first.version(),
            new com.cimi.teams.context.application.SharedContext.Entry(
                "订单约定", "以支付时间为准", null, null),
            aliceUserId);
    assertThat(changed.version()).isEqualTo(first.version() + 1);
    assertThatThrownBy(() -> shared.remove(teamId, null, first.id(), first.version(), aliceUserId))
        .isInstanceOf(BizException.class);
    var ref =
        shared.create(
            teamId,
            mainTaskId,
            new com.cimi.teams.context.application.SharedContext.Entry(
                "参考", "见团队约定", "MEMORY", first.id()),
            aliceUserId);
    assertThat(shared.list(teamId, mainTaskId, bobUserId))
        .extracting(e -> e.refId())
        .contains(first.id());
    assertThatThrownBy(
            () -> shared.remove(teamId, null, first.id(), changed.version(), aliceUserId))
        .isInstanceOf(BizException.class);
    shared.remove(teamId, mainTaskId, ref.id(), ref.version(), aliceUserId);
    shared.remove(teamId, null, first.id(), changed.version(), aliceUserId);
    assertThat(shared.list(teamId, null, bobUserId))
        .extracting(e -> e.id())
        .doesNotContain(first.id());
    assertThatThrownBy(
            () ->
                shared.create(
                    teamId,
                    mainTaskId,
                    new com.cimi.teams.context.application.SharedContext.Entry(
                        "失效", "说明", "MEMORY", first.id()),
                    aliceUserId))
        .isInstanceOf(BizException.class);
  }

  @Autowired com.cimi.teams.grant.application.Delegations delegations;

  @Test
  @Order(13)
  void revokeDelegationIsolatesOnlyAffectedMember() {
    String taskId = createStagedTask("委托");
    var task = taskFacade.findTaskById(taskId).orElseThrow();
    var session = sessionFacade.ensureTeamSession(teamId, "TASK", task.conversationId(), taskId);
    var dev = sessionFacade.ensureMemberSession(session.id(), devAgentMemberId);
    var other = sessionFacade.ensureMemberSession(session.id(), leaderAgentMemberId);
    var token =
        sessionFacade.issueMcpCredential(dev.id(), "delegate-worker", Duration.ofMinutes(5));
    var item =
        new EnqueueMailboxItemCommand(
            dev.id(),
            devAgentMemberId,
            session.id(),
            teamId,
            "TASK_ASSIGNED",
            "TASK",
            taskId,
            taskId,
            3,
            "delegate:" + taskId,
            true,
            null,
            0,
            java.time.LocalDateTime.now());
    mailboxFacade.enqueueItems(List.of(item));
    var expires = java.time.Instant.now().plusSeconds(600);
    String grant =
        delegations.delegate(taskId, devAgentMemberId, "orders", "read", expires, bobUserId);
    assertThat(delegations.active(grant, taskId, devAgentMemberId, "orders", "read", bobUserId))
        .isTrue();
    assertThat(delegations.active(grant, taskId, leaderAgentMemberId, "orders", "read", bobUserId))
        .isFalse();
    assertThatThrownBy(() -> delegations.revoke(grant, aliceUserId))
        .isInstanceOf(BizException.class);
    long start = System.nanoTime();
    delegations.revoke(grant, bobUserId);
    delegations.revoke(grant, bobUserId);
    assertThat(delegations.active(grant, taskId, devAgentMemberId, "orders", "read", bobUserId))
        .isFalse();
    assertThatThrownBy(
            () -> sessionFacade.validateMcpCredential(token.rawToken(), "delegate-worker"))
        .isInstanceOf(BizException.class);
    assertThat(sessionFacade.findMemberSessionById(dev.id()).orElseThrow().status())
        .isEqualTo("CLOSED");
    assertThat(java.time.Duration.ofNanos(System.nanoTime() - start))
        .isLessThan(java.time.Duration.ofSeconds(5));
    assertAudit("grant.revoke", grant, bobUserId);
    assertThat(sessionFacade.findMemberSessionById(other.id()).orElseThrow().status())
        .isEqualTo("ACTIVE");
    assertThat(
            database.queryForObject(
                "select status from mb_mailbox_item where dedup_key=?",
                String.class,
                "delegate:" + taskId))
        .isEqualTo("CANCELLED");
    String timed =
        delegations.delegate(taskId, leaderAgentMemberId, "orders", "read", expires, bobUserId);
    assertThatThrownBy(() -> delegations.renew(timed, 0, expires.plusSeconds(900), aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> delegations.renew(timed, 0, expires.minusSeconds(1), bobUserId))
        .isInstanceOf(BizException.class);
    delegations.renew(timed, 0, expires.plusSeconds(900), bobUserId);
    assertThat(delegations.list(bobUserId))
        .filteredOn(d -> d.id().equals(timed))
        .extracting(d -> d.version())
        .containsExactly(1);
    assertThatThrownBy(() -> delegations.renew(timed, 0, expires.plusSeconds(1800), bobUserId))
        .isInstanceOf(BizException.class);
    delegations.scan();
    delegations.scan();
    assertThat(
            database.queryForObject(
                "select count(*) from nt_notification where type='DELEGATION_EXPIRING' and ref_id=? and user_id=?",
                Integer.class,
                timed,
                bobUserId))
        .isOne();
    database.update(
        "update gr_delegation set expires_at=now()-interval '1 second' where id=?", timed);
    assertThat(delegations.active(timed, taskId, leaderAgentMemberId, "orders", "read", bobUserId))
        .isFalse();
    assertThatThrownBy(() -> delegations.renew(timed, 1, expires.plusSeconds(3600), bobUserId))
        .isInstanceOf(BizException.class);
    delegations.scan();
    delegations.scan();
    assertThat(sessionFacade.findMemberSessionById(other.id()).orElseThrow().status())
        .isEqualTo("CLOSED");
    assertThat(
            database.queryForObject(
                "select count(*) from nt_notification where type='DELEGATION_EXPIRED' and ref_id=?",
                Integer.class,
                timed))
        .isOne();
  }

  @Autowired ContextGrpcService workerContext;

  private ActivationContext readWorkerContext(ClaimBatchResultDto batch) {
    var result = new java.util.concurrent.CompletableFuture<ActivationContext>();
    workerContext.getActivationContext(
        GetActivationContextRequest.newBuilder()
            .setActivationId(batch.activationId())
            .setFencingToken(batch.fencingToken())
            .setForceBootstrap(true)
            .build(),
        new StreamObserver<ActivationContext>() {
          public void onNext(ActivationContext value) {
            result.complete(value);
          }

          public void onError(Throwable error) {
            result.completeExceptionally(error);
          }

          public void onCompleted() {
            if (!result.isDone())
              result.completeExceptionally(new AssertionError("Missing context"));
          }
        });
    return result.orTimeout(10, java.util.concurrent.TimeUnit.SECONDS).join();
  }

  private String publishPackFile(com.cimi.teams.task.api.TaskDto task, String name, String title) {
    String path = name + ".md";
    workspaceFacade.registerFile(
        new RegisterFileCommand(
            task.workspaceId(),
            path,
            "pack-" + name,
            path,
            42L,
            "text/markdown",
            name + "-hash",
            "TASK",
            task.id(),
            aliceUserId));
    return workspaceFacade
        .publishArtifactVersion(
            new PublishArtifactCommand(
                teamId,
                task.id(),
                task.id(),
                task.workspaceId(),
                path,
                null,
                title,
                null,
                null,
                "TEAM",
                aliceMemberId,
                null,
                "pack-" + name + "-1"))
        .version()
        .id();
  }

  private String packVerification(
      com.cimi.teams.integration.application.PackService.Link link, List<String> inputs) {
    var record = startPackVerification(link, inputs, 1);
    approvalFacade.decideTodo(
        new DecideTodoCommand(
            record.todoId(), aliceUserId, "APPROVE", "通过", null, "WORKBENCH", null, false, null));
    return record.id();
  }

  private com.cimi.teams.approval.api.AcceptanceRecordDto startPackVerification(
      com.cimi.teams.integration.application.PackService.Link link,
      List<String> inputs,
      int round) {
    return approvalFacade.submitAcceptance(
        new SubmitAcceptanceCommand(
            teamId,
            link.sessionId(),
            link.taskId(),
            "独立验证",
            "MANUAL",
            "VERIFICATION",
            round,
            inputs,
            devAgentMemberId,
            "检查",
            aliceUserId,
            aliceUserId,
            LocalDateTime.now().plusHours(1),
            aliceUserId));
  }

  private void verifyTakeover(String linkId) {
    var received = new java.util.ArrayList<String>();
    var backup =
        new com.cimi.teams.integration.application.PackWebhookDispatcher(
            database,
            (url, sign, body) -> received.add(body),
            "PACK01",
            "https://example.invalid",
            "secret",
            2,
            1000);
    var first =
        new com.cimi.teams.integration.application.PackWebhookDispatcher(
            database,
            (url, sign, body) -> {
              java.util.concurrent.CompletableFuture.runAsync(backup::scan)
                  .orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                  .join();
              assertThat(received).isEmpty();
              assertThat(
                      database.update(
                          "update int_pack_event set next_retry_at=now() where link_id=? and claim_token is not null",
                          linkId))
                  .isOne();
              java.util.concurrent.CompletableFuture.runAsync(backup::scan)
                  .orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                  .join();
              assertThat(received).hasSizeGreaterThanOrEqualTo(2);
              assertThat(received.get(0)).isEqualTo(body);
              throw new IllegalStateException("late failure");
            },
            "PACK01",
            "https://example.invalid",
            "secret",
            2,
            1000);
    first.scan();
    assertThat(received).isNotEmpty();
    assertThat(
            database.queryForObject(
                "select count(*) from int_pack_event where link_id=? and not delivered and not dead_lettered",
                Integer.class,
                linkId))
        .isZero();
  }

  private void verifyWebhook(String linkId) {
    var calls = new java.util.ArrayList<String>();
    com.cimi.teams.integration.application.PackWebhookClient client =
        (url, signature, payload) -> {
          assertThat(signature)
              .isEqualTo(
                  com.cimi.teams.integration.domain.PackWebhookSigner.headerValue(
                      "secret", payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
          assertThat(payload).contains(linkId, "delegate-1", "ACCEPTED");
          calls.add(payload);
          if (calls.size() == 1) throw new IllegalStateException("private response");
        };
    var dispatcher =
        new com.cimi.teams.integration.application.PackWebhookDispatcher(
            database, client, "PACK01", "https://example.invalid", "secret", 2, 60000);
    dispatcher.scan();
    dispatcher.scan();
    assertThat(calls).hasSize(1);
    assertThat(
            database.update(
                "update int_pack_event set next_retry_at=now() where link_id=? and attempts=1 and last_error='IllegalStateException' and not delivered",
                linkId))
        .isOne();
    dispatcher.scan();
    dispatcher.scan();
    assertThat(calls).containsExactly(calls.get(0), calls.get(0));
    assertThat(
            database.queryForObject(
                "select delivered and attempts=2 and last_error is null and next_retry_at is null from int_pack_event where link_id=? and seq=1",
                Boolean.class,
                linkId))
        .isTrue();
  }

  @Autowired com.cimi.teams.integration.application.PackService pack;

  @Test
  @Order(14)
  void packDelegationAndRejectionReplay() {
    var request =
        new com.cimi.teams.integration.application.PackService.Request(
            "PACK01", "business-1", "delegate-1", teamId, "交付订单报告");
    assertThat(pack.teams("PACK01", aliceUserId)).isEmpty();
    assertThatThrownBy(() -> pack.delegate(request, aliceUserId)).isInstanceOf(BizException.class);
    var versionId =
        orgService
            .createVersion(
                teamId,
                aliceUserId,
                false,
                new com.cimi.teams.org.application.CreateTeamVersionCommand("Pack", null))
            .id();
    assertThatThrownBy(() -> pack.enable("PACK01", teamId, versionId, bobUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> pack.enable("PACK01", teamId, "foreign", aliceUserId))
        .isInstanceOf(BizException.class);
    pack.enable("PACK01", teamId, versionId, aliceUserId);
    var link = pack.delegate(request, aliceUserId);
    assertThat(link.teamVersionId()).isEqualTo(versionId);
    pack.disable("PACK01", teamId, aliceUserId);
    assertThat(pack.delegate(request, aliceUserId)).isEqualTo(link);
    assertThat(pack.teams("PACK01", aliceUserId)).isEmpty();
    assertThatThrownBy(
            () ->
                pack.delegate(
                    new com.cimi.teams.integration.application.PackService.Request(
                        "PACK01", "other", "other", teamId, "新委托"),
                    aliceUserId))
        .isInstanceOf(BizException.class);
    pack.enable("PACK01", teamId, versionId, aliceUserId);
    verifyWebhook(link.id());
    assertThat(pack.delegate(request, aliceUserId)).isEqualTo(link);
    assertThatThrownBy(
            () ->
                pack.delegate(
                    new com.cimi.teams.integration.application.PackService.Request(
                        "PACK01", "different", "delegate-1", teamId, "交付订单报告"),
                    aliceUserId))
        .isInstanceOf(BizException.class);
    var status = pack.status(link.id(), aliceUserId);
    assertThatThrownBy(() -> pack.status(link.id(), bobUserId)).isInstanceOf(BizException.class);
    var paused =
        pack.control(
            link.id(),
            com.cimi.teams.integration.application.PackService.Control.PAUSE,
            "暂停验收",
            status.taskVersion(),
            aliceUserId);
    assertThat(paused.taskStatus()).isEqualTo("PAUSED");
    var failing =
        new com.cimi.teams.integration.application.PackWebhookDispatcher(
            database,
            (url, sign, body) -> {
              throw new IllegalStateException();
            },
            "PACK01",
            "https://example.invalid",
            "secret",
            1,
            1000);
    failing.scan();
    failing.scan();
    assertThat(
            database.queryForObject(
                "select dead_lettered and attempts=1 and next_retry_at is null from int_pack_event where link_id=? and kind='PAUSED'",
                Boolean.class,
                link.id()))
        .isTrue();
    pack.control(
        link.id(),
        com.cimi.teams.integration.application.PackService.Control.RESUME,
        null,
        paused.taskVersion(),
        aliceUserId);
    assertThat(pack.teams("PACK01", aliceUserId)).extracting(t -> t.id()).contains(teamId);
    assertThat(pack.teams("OTHER", aliceUserId)).isEmpty();
    assertThat(pack.teams("PACK01", bobUserId)).extracting(t -> t.id()).doesNotContain(teamId);
    var input =
        new com.cimi.teams.integration.application.PackService.Message("pack-msg-1", "补充订单");
    assertThatThrownBy(() -> pack.send(link.id(), input, bobUserId))
        .isInstanceOf(BizException.class);
    var sent = pack.send(link.id(), input, aliceUserId);
    assertThat(sent.senderMemberId()).isEqualTo(aliceMemberId);
    assertThat(sent.conversationId())
        .isEqualTo(taskFacade.findTaskById(link.taskId()).orElseThrow().conversationId());
    assertThat(pack.send(link.id(), input, aliceUserId).id()).isEqualTo(sent.id());
    var todo =
        approvalFacade.createTodo(
            new com.cimi.teams.approval.api.CreateHumanTodoCommand(
                "CLARIFICATION",
                "请确认",
                "{}",
                teamId,
                link.sessionId(),
                link.taskId(),
                "TASK",
                link.taskId(),
                null,
                aliceMemberId,
                null,
                aliceUserId,
                null,
                null,
                null,
                aliceUserId));
    verifyTakeover(link.id());
    var answer =
        new com.cimi.teams.integration.application.PackService.TodoDecision(
            "ANSWERED", "已确认", null, todo.version(), false, null);
    assertThatThrownBy(() -> pack.decideTodo(link.id(), todo.id(), answer, bobUserId))
        .isInstanceOf(BizException.class);
    assertThat(pack.decideTodo(link.id(), todo.id(), answer, aliceUserId).decidedVia())
        .isEqualTo("PACK");
    var task = taskFacade.findTaskById(link.taskId()).orElseThrow();
    assertThat(sessionFacade.findTeamSessionById(link.sessionId()).orElseThrow().rootTaskId())
        .isEqualTo(task.id());
    String version = publishPackFile(task, "report", "订单报告");
    String checks = publishPackFile(task, "checks", "独立检查");
    String draft = publishPackFile(task, "draft", "未交付草稿");
    workspaceFacade.markArtifactVersionAcceptance(draft, true, aliceUserId);
    packVerification(link, List.of(draft));
    String evidence = packVerification(link, List.of(checks));
    packVerification(link, List.of(version, checks));
    workspaceFacade.markArtifactVersionAcceptance(checks, true, aliceUserId);
    var reject =
        new com.cimi.teams.integration.application.PackService.Decision(
            "decision-1", version, false, "请补充测试证据");
    assertThatThrownBy(() -> pack.decide(link.id(), reject, aliceUserId))
        .isInstanceOf(BizException.class);
    workspaceFacade.markArtifactVersionAcceptance(version, true, aliceUserId);
    stages.move(task.id(), Action.APPROVE, 0, aliceUserId);
    stages.move(task.id(), Action.ADVANCE, 1, aliceUserId);
    taskApplication.submitTask(
        task.id(),
        new com.cimi.teams.task.api.SubmitTaskCommand(
            List.of(version, checks), "内部交付", null, aliceUserId));
    assertThatThrownBy(
            () ->
                pack.decide(
                    link.id(),
                    new com.cimi.teams.integration.application.PackService.Decision(
                        "decision-1", version, false, "请补充测试证据", List.of("foreign")),
                    aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                pack.decide(
                    link.id(),
                    new com.cimi.teams.integration.application.PackService.Decision(
                        "decision-1", draft, false, "未提交"),
                    aliceUserId))
        .isInstanceOf(BizException.class);
    var result = pack.decide(link.id(), reject, aliceUserId);
    assertThat(pack.status(link.id(), aliceUserId).artifactVersionIds())
        .containsExactly(version, checks, draft);
    assertThat(pack.status(link.id(), aliceUserId).submittedVersionIds())
        .containsExactlyInAnyOrder(version, checks);
    var plan = pack.status(result.reworkId(), aliceUserId).reworkPlan();
    assertThat(plan.sourceLinkId()).isEqualTo(link.id());
    assertThat(plan.affectedVersionIds()).containsExactly(version);
    assertThat(plan.reusedVerificationIds()).containsExactly(evidence);
    var rework = pack.status(result.reworkId(), aliceUserId).link();
    reviews.wake(rework.taskId(), devAgentMemberId, "rework-check", aliceUserId);
    var member = sessionFacade.ensureMemberSession(rework.sessionId(), devAgentMemberId);
    var batch = mailboxFacade.claimBatch(member.id(), "rework-worker", 1);
    assertThat(batch.activationId()).isNotBlank();
    var snapshot = readWorkerContext(batch).getTask();
    assertThat(snapshot.getTaskId()).isEqualTo(rework.taskId());
    assertThat(snapshot.hasRework()).isTrue();
    assertThat(snapshot.getRework().getSourceLinkId()).isEqualTo(link.id());
    assertThat(snapshot.getRework().getAffectedVersionIdsList()).containsExactly(version);
    assertThat(snapshot.getRework().getReusedVerificationsList())
        .singleElement()
        .satisfies(
            ref -> {
              assertThat(ref.getVerificationId()).isEqualTo(evidence);
              assertThat(ref.getInputVersionIdsList()).containsExactly(checks);
            });

    assertThat(pack.forTask("other-team", rework.taskId())).isEmpty();
    assertThat(pack.forTask(teamId, link.taskId())).isEmpty();
    var nextRound = startPackVerification(link, List.of(checks), 2);
    assertThat(nextRound.id()).isNotEqualTo(evidence);
    var refreshed = readWorkerContext(batch).getTask().getRework();
    assertThat(refreshed.getAffectedVersionIdsList()).containsExactly(version);
    assertThat(refreshed.getReusedVerificationsList()).isEmpty();
    approvalFacade.decideTodo(
        new DecideTodoCommand(
            nextRound.todoId(),
            aliceUserId,
            "APPROVE",
            "新轮次通过",
            null,
            "WORKBENCH",
            null,
            false,
            null));
    assertThat(readWorkerContext(batch).getTask().getRework().getReusedVerificationsList())
        .isEmpty();
    assertThat(pack.status(result.reworkId(), aliceUserId).reworkPlan()).isEqualTo(plan);
    assertThatThrownBy(
            () ->
                pack.decide(
                    link.id(),
                    new com.cimi.teams.integration.application.PackService.Decision(
                        "decision-1", version, false, "请补充测试证据", List.of(checks)),
                    aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> pack.decideTodo(result.reworkId(), todo.id(), answer, aliceUserId))
        .isInstanceOf(BizException.class)
        .hasMessageContaining("待办");
    assertThat(result.reworkId()).isNotBlank();
    assertThat(pack.decide(link.id(), reject, aliceUserId)).isEqualTo(result);
    assertThat(taskFacade.findTaskById(task.id()).orElseThrow().status()).isEqualTo("COMPLETED");
    assertThat(pack.events(link.id(), 0, aliceUserId))
        .extracting(e -> e.kind())
        .contains("ACCEPTED", "ARTIFACT_PUBLISHED", "COMPLETED", "REJECTED");
    assertThat(pack.events(link.id(), result.sequence(), aliceUserId)).isEmpty();
  }

  @Autowired com.cimi.teams.task.application.Handoffs handoffs;

  @Test
  @Order(15)
  void takeoverStopsAgentAndReturnPreservesNotes() {
    String root = createStagedTask("交接根任务");
    var task =
        taskFacade.createSubtask(
            root,
            new CreateSubtaskCommand(
                "开发",
                "开发说明",
                "测试通过",
                devAgentMemberId,
                aliceMemberId,
                "MANUAL",
                "HIGH",
                null,
                List.of(),
                aliceUserId));
    var take =
        handoffs.transfer(
            task.id(), task.version(), aliceMemberId, "处理接口", "已完成建模", List.of(), aliceUserId);
    assertThat(taskFacade.findTaskById(task.id()).orElseThrow().assigneeMemberId())
        .isEqualTo(aliceMemberId);
    assertThat(
            database.queryForObject(
                "select count(*) from mb_mailbox_item where task_id=? and status='READY'",
                Integer.class,
                task.id()))
        .isZero();
    assertThatThrownBy(
            () ->
                handoffs.transfer(
                    task.id(),
                    task.version(),
                    devAgentMemberId,
                    "回交",
                    "说明",
                    List.of(),
                    aliceUserId))
        .isInstanceOf(BizException.class);
    var current = taskFacade.findTaskById(task.id()).orElseThrow();
    var returned =
        handoffs.transfer(
            task.id(), current.version(), devAgentMemberId, "回交", "接口已修复", List.of(), aliceUserId);
    assertThat(returned.fromMember()).isEqualTo(take.toMember());
    assertThat(handoffs.history(task.id(), aliceUserId))
        .extracting(h -> h.progress())
        .containsExactly("已完成建模", "接口已修复");
    assertThat(
            database.queryForObject(
                "select count(*) from mb_mailbox_item where task_id=? and status='READY'",
                Integer.class,
                task.id()))
        .isEqualTo(1);
  }

  private MessageDto mentionVerification(String thread, String request, Map<String, Object> refs) {
    return imFacade.sendMessage(
        new SendMessageCommand(
            thread,
            request,
            aliceMemberId,
            "HUMAN",
            "TEXT",
            "NORMAL",
            Map.of("text", "请验证"),
            "请验证",
            List.of(new MentionInput("MEMBER", devAgentMemberId)),
            null,
            refs,
            "USER",
            null,
            0,
            null,
            null,
            null,
            false));
  }

  private int verificationCount(String id) {
    return database.queryForObject(
        "select count(*) from mb_mailbox_item where trigger_ref_type='VERIFICATION' and trigger_ref_id=? and team_member_id=?",
        Integer.class,
        id,
        devAgentMemberId);
  }

  private SubmitAcceptanceCommand verification(String version) {
    return verification(version, 1);
  }

  private SubmitAcceptanceCommand verification(String version, int round) {
    return new SubmitAcceptanceCommand(
        teamId,
        teamSessionId,
        mainTaskId,
        "验证报告",
        "MANUAL",
        "VERIFICATION",
        round,
        List.of(version),
        devAgentMemberId,
        "测试验证",
        aliceUserId,
        aliceUserId,
        LocalDateTime.now().plusHours(1),
        aliceUserId);
  }

  @Test
  @Order(16)
  void delayedReportOnlyAffectsItsOwnInputVersion() {
    taskFacade.resumeTask(mainTaskId, null, aliceUserId);
    reviews.subscribe(
        mainTaskId, devAgentMemberId, java.time.Instant.now().plusSeconds(600), aliceUserId);
    var old = approvalFacade.submitAcceptance(verification(reportV1));
    var fresh = approvalFacade.submitAcceptance(verification(reportV2));
    assertThat(approvalFacade.findTodoById(old.todoId()).orElseThrow().status()).isEqualTo("OPEN");
    String thread = taskFacade.findTaskById(mainTaskId).orElseThrow().conversationId();
    assertThat(verificationCount(old.id())).isOne();
    assertThat(verificationCount(fresh.id())).isOne();
    var msg = mentionVerification(thread, "verify-ref", Map.of("verificationId", fresh.id()));
    assertThat(verificationCount(fresh.id())).isOne();
    assertThat(
            database.queryForList(
                "select source_type from mb_verification_source where verification_id=? and member_id=?",
                String.class,
                fresh.id(),
                devAgentMemberId))
        .containsExactlyInAnyOrder("SUBSCRIPTION", "MENTION");
    assertThat(
            database.queryForObject(
                "select count(*) from mb_mailbox_item where trigger_ref_id=?",
                Integer.class,
                msg.id()))
        .isZero();
    var ordinary = mentionVerification(thread, "ordinary-ref", Map.of());
    assertThat(
            database.queryForObject(
                "select count(*) from mb_mailbox_item where trigger_ref_id=?",
                Integer.class,
                ordinary.id()))
        .isOne();
    assertThat(approvalFacade.submitAcceptance(verification(reportV2)).id()).isEqualTo(fresh.id());
    approvalFacade.decideTodo(
        new DecideTodoCommand(
            old.todoId(), aliceUserId, "APPROVE", "旧版验证通过", null, "WORKBENCH", null, false, null));
    assertThat(approvalFacade.findTodoById(fresh.todoId()).orElseThrow().status())
        .isEqualTo("OPEN");
    assertThat(
            database.queryForObject(
                "select status from mb_mailbox_item where trigger_ref_id=? and team_member_id=?",
                String.class,
                old.id(),
                devAgentMemberId))
        .isEqualTo("CANCELLED");
    assertThat(
            database.queryForObject(
                "select status from mb_mailbox_item where trigger_ref_id=? and team_member_id=?",
                String.class,
                fresh.id(),
                devAgentMemberId))
        .isEqualTo("READY");
    assertThat(workspaceFacade.getArtifactVersion(reportV1).orElseThrow().status())
        .isEqualTo("REJECTED");
    assertThat(approvalFacade.listAcceptanceRecords(mainTaskId))
        .filteredOn(r -> "VERIFICATION".equals(r.purpose()))
        .hasSize(2);
  }

  @Test
  @Order(21)
  void concurrentVerificationReplayAndMentionShareOneDispatch() throws Exception {
    reviews.cancel(mainTaskId, devAgentMemberId, aliceUserId);
    var next = approvalFacade.submitAcceptance(verification(reportV2, 2));
    var unrelated =
        mentionVerification(teamChannelId, "verify-unrelated", Map.of("verificationId", next.id()));
    assertThat(
            database.queryForObject(
                "select count(*) from mb_mailbox_item where trigger_ref_type='MESSAGE' and trigger_ref_id=?",
                Integer.class,
                unrelated.id()))
        .isOne();
    assertThat(verificationCount(next.id())).isZero();
    reviews.subscribe(
        mainTaskId, devAgentMemberId, java.time.Instant.now().plusSeconds(600), aliceUserId);
    assertThat(verificationCount(next.id())).isOne();
    var event =
        new com.cimi.teams.approval.api.VerificationRequested(next.id(), mainTaskId, teamId);
    String thread = taskFacade.findTaskById(mainTaskId).orElseThrow().conversationId();
    var barrier = new java.util.concurrent.CyclicBarrier(2);
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var replay =
          pool.submit(
              () -> {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                reviews.onVerification(event);
                return true;
              });
      var mention =
          pool.submit(
              () -> {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return mentionVerification(
                    thread, "verify-concurrent", Map.of("verificationId", next.id()));
              });
      replay.get(15, java.util.concurrent.TimeUnit.SECONDS);
      mention.get(15, java.util.concurrent.TimeUnit.SECONDS);
    } finally {
      pool.shutdownNow();
    }
    reviews.onVerification(event);
    assertThat(verificationCount(next.id())).isOne();
    assertThat(
            database.queryForList(
                "select source_type from mb_verification_source where verification_id=? and member_id=?",
                String.class,
                next.id(),
                devAgentMemberId))
        .containsExactlyInAnyOrder("SUBSCRIPTION", "MENTION");
  }

  @Test
  @Order(17)
  void publishedModesAndStaticReviewFollowTaskSnapshot() {
    var direct =
        publisher.publish(
            teamId,
            new Publish("测试流程" + teamId, 3, "直接协作", List.of(), "DIRECT", List.of(devAgentMemberId)),
            aliceUserId);
    assertThat(direct.routingPolicy().leaderDefaultForHumanEnabled()).isFalse();
    var task =
        taskFacade.createTask(
            new CreateTaskCommand(
                teamId,
                null,
                "静态验收",
                null,
                "完成",
                aliceMemberId,
                aliceMemberId,
                bobMemberId,
                "MANUAL",
                "HIGH",
                null,
                true,
                aliceUserId));
    var leader =
        publisher.publish(
            teamId,
            new Publish("测试流程" + teamId, 4, "中心化", List.of(), "LEADER_CENTRALIZED", List.of()),
            aliceUserId);
    assertThat(leader.routingPolicy().leaderDefaultForHumanEnabled()).isTrue();
    taskApplication.submitTask(
        task.id(),
        new com.cimi.teams.task.api.SubmitTaskCommand(List.of(reportV2), "验收", null, aliceUserId));
    assertThat(reviewCount(task.id())).isOne();
    assertThatThrownBy(
            () ->
                publisher.publish(
                    teamId,
                    new Publish("非法", 5, null, List.of(), "DIRECT", List.of(bobMemberId)),
                    aliceUserId))
        .isInstanceOf(BizException.class);
  }

  @Test
  @Order(18)
  void pausedSubscriptionAndManualWake() {
    var task =
        taskFacade.createTask(
            new CreateTaskCommand(
                teamId,
                null,
                "调度",
                null,
                "完成",
                aliceMemberId,
                aliceMemberId,
                bobMemberId,
                "MANUAL",
                "HIGH",
                null,
                true,
                aliceUserId));
    String id = task.id();
    reviews.subscribe(id, devAgentMemberId, java.time.Instant.now().plusSeconds(300), aliceUserId);
    reviews.subscribe(
        id, leaderAgentMemberId, java.time.Instant.now().plusSeconds(300), aliceUserId);
    database.update(
        "update mb_review_subscription set expires_at=now()-interval '1 second' where task_id=? and member_id=?",
        id,
        leaderAgentMemberId);
    reviews.setEnabled(id, devAgentMemberId, false, aliceUserId);
    assertThat(reviews.list(id, aliceUserId).get(0).enabled()).isFalse();
    taskApplication.submitTask(
        id,
        new com.cimi.teams.task.api.SubmitTaskCommand(List.of(reportV2), "验收", null, aliceUserId));
    assertThat(reviewCount(id)).isZero();
    reviews.setEnabled(id, devAgentMemberId, true, aliceUserId);
    reviews.setEnabled(id, devAgentMemberId, true, aliceUserId);
    assertThat(reviewCount(id)).isOne();
    assertThatThrownBy(() -> reviews.wake(id, devAgentMemberId, "req1", bobUserId))
        .isInstanceOf(BizException.class);
    reviews.wake(id, devAgentMemberId, "req1", aliceUserId);
    reviews.wake(id, devAgentMemberId, "req1", aliceUserId);
    assertThat(
            database.queryForObject(
                "select count(*) from mb_mailbox_item where task_id=? and trigger_type='MANUAL_WAKE'",
                Integer.class,
                id))
        .isEqualTo(1);
  }

  @Autowired com.cimi.teams.im.application.MessageActions actions;

  @Test
  @Order(19)
  void editsPreserveSequenceAndPersonalMarksStayPrivate() {
    var msg =
        imFacade.sendMessage(
            new SendMessageCommand(
                teamChannelId,
                "edit-test",
                aliceMemberId,
                "HUMAN",
                "TEXT",
                "ASIDE",
                Map.of("text", "初稿"),
                "初稿",
                List.of(),
                null,
                null,
                "USER",
                null,
                0,
                null,
                null,
                null,
                false));
    assertThatThrownBy(() -> actions.edit(teamChannelId, msg.id(), 0, "越权", bobUserId))
        .isInstanceOf(BizException.class);
    actions.edit(teamChannelId, msg.id(), 0, "修订", aliceUserId);
    assertThatThrownBy(() -> actions.edit(teamChannelId, msg.id(), 0, "冲突", aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(actions.history(teamChannelId, msg.id(), aliceUserId).get(0).text()).isEqualTo("初稿");
    assertThat(
            database.queryForObject(
                "select seq from im_message where id=? and content_text='修订'",
                Long.class,
                msg.id()))
        .isEqualTo(msg.seq());
    actions.mark(teamChannelId, msg.id(), "FAVORITE", true, aliceUserId);
    actions.mark(teamChannelId, msg.id(), "FAVORITE", true, aliceUserId);
    assertThat(actions.marks(teamChannelId, aliceUserId)).hasSize(1);
    assertThat(actions.marks(teamChannelId, bobUserId)).isEmpty();
    actions.mark(teamChannelId, msg.id(), "DECISION", true, aliceUserId);
    assertThat(actions.decisions(teamId, bobUserId)).anyMatch(m -> m.messageId().equals(msg.id()));
    actions.mark(teamChannelId, msg.id(), "DECISION", false, aliceUserId);
    assertThat(actions.decisions(teamId, bobUserId)).noneMatch(m -> m.messageId().equals(msg.id()));
    actions.preferences(teamChannelId, true, true, aliceUserId);
    assertThat(
            database.queryForObject(
                "select pinned and muted from im_conversation_member where conversation_id=? and user_id=?",
                Boolean.class,
                teamChannelId,
                aliceUserId))
        .isTrue();
  }

  @Test
  @Order(20)
  void conversationPolicyGuardsSends() {
    assertThatThrownBy(() -> actions.policy(teamChannelId, "SINCE_JOIN", true, false, bobUserId))
        .isInstanceOf(BizException.class);
    actions.policy(teamChannelId, "SINCE_JOIN", true, false, aliceUserId);
    var send =
        new SendMessageCommand(
            teamChannelId,
            "restricted",
            bobMemberId,
            "HUMAN",
            "TEXT",
            "ASIDE",
            Map.of("text", "消息"),
            "消息",
            List.of(),
            null,
            null,
            "USER",
            null,
            0,
            null,
            null,
            null,
            false);
    assertThatThrownBy(() -> imFacade.sendMessage(send)).isInstanceOf(BizException.class);
    actions.policy(teamChannelId, "ALL", false, true, aliceUserId);
    assertThat(imFacade.sendMessage(send).id()).isNotBlank();
  }

  @Autowired com.cimi.teams.definition.application.WorkflowDrafts drafts;

  @Test
  @Order(22)
  void draftPublicationPinsAutonomyAndProtectsHistory() {
    String name = "测试流程" + teamId;
    var before = createStagedTask("策略发布前");
    var prior = publisher.history(teamId, aliceUserId).get(0);
    var copy = drafts.copy(teamId, prior.versionId(), aliceUserId);
    assertThat(copy.input().expectedVersion()).isEqualTo(5);
    assertThatThrownBy(() -> drafts.read(teamId, bobUserId)).isInstanceOf(BizException.class);
    var invalid =
        new Publish(
            name, 5, null, List.of(), "DIRECT", List.of(), Map.of("claimTask", List.of("INVALID")));
    assertThatThrownBy(() -> publisher.preview(teamId, invalid, aliceUserId))
        .isInstanceOf(BizException.class);
    var broken = drafts.save(teamId, copy.revision(), invalid, aliceUserId);
    assertThatThrownBy(() -> drafts.publish(teamId, broken.revision(), aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(drafts.read(teamId, aliceUserId).revision()).isEqualTo(broken.revision());
    var input =
        new Publish(
            name,
            5,
            "受限",
            List.of(),
            "DIRECT",
            List.of(),
            Map.of(
                "createTask",
                List.of("OWNER"),
                "createSubtask",
                List.of("OWNER"),
                "assignTask",
                List.of("OWNER"),
                "editDependency",
                List.of("OWNER"),
                "claimTask",
                List.of("LEADER")),
            new com.cimi.teams.definition.api.TaskDefaults("须有验收报告", "MANUAL"));
    var draft = drafts.save(teamId, broken.revision(), input, aliceUserId);
    assertThatThrownBy(() -> drafts.delete(teamId, copy.revision(), aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(publisher.preview(teamId, input, aliceUserId).autonomy().get("claimTask"))
        .containsExactly("LEADER");
    assertThat(publisher.history(teamId, aliceUserId).get(0).versionNo()).isEqualTo(5);
    assertThat(drafts.publish(teamId, draft.revision(), aliceUserId).versionNo()).isEqualTo(6);
    assertThatThrownBy(() -> drafts.read(teamId, aliceUserId)).isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                taskFacade.createTask(
                    new CreateTaskCommand(
                        teamId, null, "越权", null, null, null, null, null, "SELF", "HIGH", null,
                        false, bobUserId)))
        .isInstanceOf(BizException.class);
    var after = createStagedTask("策略发布后");
    var child =
        new CreateSubtaskCommand(
            "拆分", null, null, null, null, "SELF", "HIGH", null, List.of(), bobUserId);
    var oldChild = taskFacade.createSubtask(before, child);
    assertThat(oldChild.id()).isNotBlank();
    assertThat(oldChild.completionCriteria()).isNull();
    assertThatThrownBy(
            () -> taskFacade.assignTask(oldChild.id(), devAgentMemberId, null, bobUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                taskFacade.createSubtask(
                    before,
                    new CreateSubtaskCommand(
                        "带分配",
                        null,
                        null,
                        devAgentMemberId,
                        null,
                        "SELF",
                        "HIGH",
                        null,
                        List.of(),
                        bobUserId)))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                taskFacade.createSubtask(
                    before,
                    new CreateSubtaskCommand(
                        "带依赖",
                        null,
                        null,
                        null,
                        null,
                        "SELF",
                        "HIGH",
                        null,
                        List.of(oldChild.id()),
                        bobUserId)))
        .isInstanceOf(BizException.class);
    var other = taskFacade.createSubtask(before, child);
    assertThatThrownBy(() -> taskFacade.addDependency(other.id(), oldChild.id(), bobUserId))
        .isInstanceOf(BizException.class);
    var edge = taskFacade.addDependency(other.id(), oldChild.id(), aliceUserId);
    assertThatThrownBy(() -> taskApplication.removeDependency(other.id(), edge.id(), bobUserId))
        .isInstanceOf(BizException.class);
    taskApplication.removeDependency(other.id(), edge.id(), aliceUserId);
    assertThatThrownBy(() -> taskFacade.createSubtask(after, child))
        .isInstanceOf(BizException.class);
    var ready =
        taskFacade.createTask(
            new CreateTaskCommand(
                teamId,
                null,
                "待认领",
                null,
                null,
                null,
                null,
                null,
                null,
                "HIGH",
                null,
                false,
                aliceUserId));
    assertThat(ready.acceptanceMode()).isEqualTo("MANUAL");
    assertThat(ready.completionCriteria()).isEqualTo("须有验收报告");
    var explicit =
        taskFacade.createSubtask(
            ready.id(),
            new CreateSubtaskCommand(
                "覆盖默认", null, "显式条件", null, null, "SELF", "HIGH", null, List.of(), aliceUserId));
    assertThat(explicit.acceptanceMode()).isEqualTo("SELF");
    assertThat(explicit.completionCriteria()).isEqualTo("显式条件");
    assertThatThrownBy(() -> taskFacade.claimTask(ready.id(), devAgentMemberId, null))
        .isInstanceOf(BizException.class);
    assertThat(taskFacade.claimTask(ready.id(), leaderAgentMemberId, null).assigneeMemberId())
        .isEqualTo(leaderAgentMemberId);
    var discarded = drafts.copy(teamId, prior.versionId(), aliceUserId);
    drafts.delete(teamId, discarded.revision(), aliceUserId);
    assertThat(publisher.history(teamId, aliceUserId)).hasSize(6);
  }

  private RouteDecisionDto routeTurn(
      String conversation, String message, String member, String type) {
    var saved =
        imFacade.sendMessage(
            new SendMessageCommand(
                conversation,
                message,
                member,
                type,
                "TEXT",
                "NORMAL",
                Map.of("text", message),
                message,
                List.of(),
                null,
                null,
                "HUMAN".equals(type) ? "USER" : "ACTIVATION",
                null,
                "HUMAN".equals(type) ? 0 : 1,
                null,
                null,
                null,
                false));
    return routerFacade.listRouteDecisions(conversation, 50).stream()
        .filter(r -> r.messageId().equals(saved.id()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  @Order(23)
  void lateTaskSessionAndRoutingUsePinnedVersion() {
    String task = createStagedTask("延迟创建会话");
    String conversation = taskFacade.findTaskById(task).orElseThrow().conversationId();
    var prior = publisher.history(teamId, aliceUserId).get(0);
    publisher.publish(
        teamId,
        new Publish("测试流程" + teamId, 6, "新版会话", List.of(), "LEADER_CENTRALIZED", List.of()),
        aliceUserId);
    var session = sessionFacade.ensureTeamSession(teamId, "TASK", conversation, task);
    assertThat(session.collabDefinitionVersionId()).isEqualTo(prior.versionId());
    var old = routeTurn(conversation, "snapshot-old", aliceMemberId, "HUMAN");
    assertThat(old.ruleVersion()).isEqualTo("v6");
    assertThat(old.teamSessionId()).isEqualTo(session.id());
    assertThat(old.targetMemberIds()).isEmpty();
    String fresh = createStagedTask("新版会话");
    var latest =
        routeTurn(
            taskFacade.findTaskById(fresh).orElseThrow().conversationId(),
            "snapshot-new",
            aliceMemberId,
            "HUMAN");
    assertThatThrownBy(() -> sessionFacade.forMessage(teamId, conversation, latest.teamSessionId()))
        .isInstanceOf(BizException.class);
    assertThat(latest.ruleVersion()).isEqualTo("v7");
    assertThat(latest.targetMemberIds()).containsExactly(leaderAgentMemberId);
  }

  @Autowired com.cimi.teams.router.application.RoundtableTurns turns;

  private Publish roundtable(List<String> members, int rounds) {
    return new Publish(
        "测试流程" + teamId,
        7,
        "讨论验收方案",
        List.of(),
        "ROUNDTABLE",
        List.of(),
        null,
        null,
        new com.cimi.teams.definition.api.Roundtable(members, rounds));
  }

  @Test
  @Order(24)
  void roundtableAdvancesOnlyOnExpectedSpeakerAndStops() {
    var members = List.of(devAgentMemberId, leaderAgentMemberId);
    assertThatThrownBy(() -> publisher.publish(teamId, roundtable(members, 0), aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                publisher.publish(
                    teamId,
                    roundtable(List.of(devAgentMemberId, devAgentMemberId), 2),
                    aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () ->
                publisher.publish(
                    teamId, roundtable(List.of(bobMemberId, devAgentMemberId), 2), aliceUserId))
        .isInstanceOf(BizException.class);
    var published = publisher.publish(teamId, roundtable(members, 2), aliceUserId);
    assertThat(publisher.history(teamId, aliceUserId).get(0).roundtable().participants())
        .isEqualTo(members);
    String thread =
        taskFacade.findTaskById(createStagedTask("两轮讨论")).orElseThrow().conversationId();
    var first = routeTurn(thread, "rt-open", aliceMemberId, "HUMAN");
    assertThat(first.targetMemberIds()).containsExactly(devAgentMemberId);
    assertThat(routeTurn(thread, "rt-open", aliceMemberId, "HUMAN").id()).isEqualTo(first.id());
    assertThat(routeTurn(thread, "rt-wrong", leaderAgentMemberId, "AGENT").targetMemberIds())
        .isEmpty();
    assertThat(routeTurn(thread, "rt-extra", aliceMemberId, "HUMAN").targetMemberIds()).isEmpty();
    assertThat(routeTurn(thread, "rt-1", devAgentMemberId, "AGENT").targetMemberIds())
        .containsExactly(leaderAgentMemberId);
    assertThat(routeTurn(thread, "rt-2", leaderAgentMemberId, "AGENT").targetMemberIds())
        .containsExactly(devAgentMemberId);
    assertThat(routeTurn(thread, "rt-3", devAgentMemberId, "AGENT").targetMemberIds())
        .containsExactly(leaderAgentMemberId);
    assertThat(routeTurn(thread, "rt-4", leaderAgentMemberId, "AGENT").targetMemberIds()).isEmpty();
    var finished = turns.read(first.teamSessionId(), aliceUserId);
    assertThat(finished.status()).isEqualTo("COMPLETED");
    assertThat(finished.completedTurns()).isEqualTo(4);
    var copy = drafts.copy(teamId, published.versionId(), aliceUserId);
    assertThat(copy.input().roundtable().rounds()).isEqualTo(2);
    drafts.delete(teamId, copy.revision(), aliceUserId);
    String other = taskFacade.findTaskById(createStagedTask("停止讨论")).orElseThrow().conversationId();
    var start = routeTurn(other, "rt-other", aliceMemberId, "HUMAN");
    assertThatThrownBy(() -> turns.stop(start.teamSessionId(), bobUserId))
        .isInstanceOf(BizException.class);
    assertThat(turns.stop(start.teamSessionId(), aliceUserId).status()).isEqualTo("STOPPED");
    assertThat(routeTurn(other, "rt-late", devAgentMemberId, "AGENT").targetMemberIds()).isEmpty();
    assertThat(
            database.queryForObject(
                "select status from mb_mailbox_item where team_session_id=? and trigger_type='ROUNDTABLE_TURN'",
                String.class,
                start.teamSessionId()))
        .isEqualTo("CANCELLED");

    String guarded =
        taskFacade.findTaskById(createStagedTask("守卫拦截")).orElseThrow().conversationId();
    var initial = routeTurn(guarded, "rt-guard-start", aliceMemberId, "HUMAN");
    var denied =
        routerFacade.routeMessage(
            new RouteMessageCommand(
                guarded,
                teamId,
                null,
                null,
                "rt-guard-block",
                devAgentMemberId,
                "AGENT",
                "NORMAL",
                "ACTIVATION",
                true,
                List.of(),
                99,
                0));
    assertThat(denied.blockedByGuard()).isTrue();
    assertThat(turns.read(initial.teamSessionId(), aliceUserId).status())
        .isEqualTo("GUARD_BLOCKED");
    String workerThread =
        taskFacade.findTaskById(createStagedTask("执行上下文")).orElseThrow().conversationId();
    var open = routeTurn(workerThread, "rt-worker", aliceMemberId, "HUMAN");
    publisher.publish(
        teamId,
        new Publish("测试流程" + teamId, 8, "更新说明", List.of(), "DIRECT", List.of()),
        aliceUserId);
    String memberSession =
        sessionFacade.ensureMemberSession(open.teamSessionId(), devAgentMemberId).id();
    database.update(
        "update mb_mailbox_item set available_at=now()-interval '1 second' where member_session_id=?",
        memberSession);
    var batch = mailboxFacade.claimBatch(memberSession, "round-worker", 1);
    assertThat(batch.activationId()).isNotBlank();
    var context =
        mailboxFacade.getActivationContext(batch.activationId(), batch.fencingToken(), true);
    assertThat(readWorkerContext(batch).getTask().hasRework()).isFalse();
    assertThat(context.instructionsMarkdown()).isEqualTo("讨论验收方案");
    assertThat(context.responseMode()).isEqualTo("ROUNDTABLE");
    assertThat(
            routeTurn(workerThread, "rt-worker-reply", devAgentMemberId, "AGENT").targetMemberIds())
        .containsExactly(leaderAgentMemberId);
  }

  @Test
  @Order(25)
  void concurrentFirstMessagesResolveToOnePinnedSession() throws Exception {
    var conversation =
        taskFacade.findTaskById(createStagedTask("并发开启")).orElseThrow().conversationId();
    var gate = new java.util.concurrent.CyclicBarrier(2);
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      java.util.concurrent.Callable<String> open =
          () -> {
            gate.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return sessionFacade.forMessage(teamId, conversation, null).id();
          };
      var first = pool.submit(open);
      var second = pool.submit(open);
      assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS))
          .isEqualTo(second.get(10, java.util.concurrent.TimeUnit.SECONDS));
    } finally {
      pool.shutdownNow();
    }
    assertThat(
            database.queryForObject(
                "select count(*) from sess_team_session where team_id=? and conversation_id=? and is_delete=0",
                Integer.class,
                teamId,
                conversation))
        .isOne();
  }

  @Autowired com.cimi.teams.grant.application.ResourceGrants resources;
  @Autowired com.cimi.teams.mailbox.adapter.TeamsMcpToolService tools;

  @Test
  @Order(26)
  void taskGrantsNarrowAndRevokeActualActivation() {
    String root = createStagedTask("资源范围");
    var child =
        taskFacade.createSubtask(
            root,
            new CreateSubtaskCommand(
                "受限子任务", null, null, null, null, "SELF", "HIGH", null, List.of(), aliceUserId));
    var read =
        new com.cimi.teams.grant.application.ResourceGrants.Input(
            "REPOSITORY", "repo-a", "read", true);
    assertThatThrownBy(() -> resources.grant(teamId, read, bobUserId))
        .isInstanceOf(BizException.class);
    String grant = resources.grant(teamId, read, aliceUserId);
    String write =
        resources.grant(
            teamId,
            new com.cimi.teams.grant.application.ResourceGrants.Input(
                "REPOSITORY", "repo-a", "write", false),
            aliceUserId);
    String pending =
        resources.grant(
            teamId,
            new com.cimi.teams.grant.application.ResourceGrants.Input(
                "CONNECTOR", "sample", "query", true),
            aliceUserId);
    resources.narrow(teamId, root, List.of(grant, pending), 0, aliceUserId);
    assertThatThrownBy(() -> resources.narrow(teamId, child.id(), List.of(write), 0, aliceUserId))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> resources.narrow(teamId, root, List.of(), 0, aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(resources.list(teamId, child.id(), devAgentMemberId, aliceUserId)).isEmpty();
    assertThat(resources.list(teamId, child.id(), null, aliceUserId))
        .extracting(g -> g.id())
        .containsExactlyInAnyOrder(grant, pending);
    reviews.wake(child.id(), devAgentMemberId, "resource-read", aliceUserId);
    var session = sessionFacade.forMessage(teamId, child.conversationId(), null);
    var target = sessionFacade.ensureMemberSession(session.id(), devAgentMemberId);
    var batch = mailboxFacade.claimBatch(target.id(), "resource-worker", 1);
    assertThat(batch.activationId()).isNotBlank();
    String token =
        sessionFacade
            .issueMcpCredential(target.id(), "resource-worker", Duration.ofMinutes(5))
            .rawToken();
    assertThat(tools.resourceAccess(token, "REPOSITORY", "repo-a", "write", true).status())
        .isEqualTo("DENIED");
    var request = tools.resourceAccess(token, "REPOSITORY", "repo-a", "read", true);
    assertThat(request.status()).isEqualTo("PENDING");
    assertThat(tools.resourceAccess(token, "REPOSITORY", "repo-a", "read", true).todoId())
        .isEqualTo(request.todoId());
    assertThatThrownBy(
            () ->
                approvalFacade.decideTodo(
                    new DecideTodoCommand(
                        request.todoId(),
                        bobUserId,
                        "APPROVE",
                        "无权",
                        null,
                        "WORKBENCH",
                        null,
                        false,
                        null)))
        .isInstanceOf(BizException.class);
    approvalFacade.decideTodo(
        new DecideTodoCommand(
            request.todoId(),
            aliceUserId,
            "APPROVE",
            "允许读取",
            null,
            "WORKBENCH",
            null,
            false,
            null));
    assertThat(tools.resourceAccess(token, "REPOSITORY", "repo-a", "read", false).status())
        .isEqualTo("ALLOWED");
    assertThat(
            database.queryForObject(
                "select count(*) from gr_resource_use where activation_id=? and grant_id=?",
                Integer.class,
                batch.activationId(),
                grant))
        .isOne();
    assertThat(resources.list(teamId, child.id(), devAgentMemberId, aliceUserId))
        .extracting(g -> g.id())
        .containsExactly(grant);
    assertThat(resources.members(teamId, grant, child.id(), aliceUserId))
        .containsExactly(devAgentMemberId);
    var open = tools.resourceAccess(token, "CONNECTOR", "sample", "query", true);
    assertThat(open.status()).isEqualTo("PENDING");
    resources.narrow(teamId, root, List.of(grant), 1, aliceUserId);
    assertThat(approvalFacade.findTodoById(open.todoId()).orElseThrow().status())
        .isEqualTo("VOIDED");
    assertThat(tools.resourceAccess(token, "CONNECTOR", "sample", "query", true).status())
        .isEqualTo("DENIED");
    resources.revoke(teamId, grant, aliceUserId);
    assertThatThrownBy(() -> tools.resourceAccess(token, "REPOSITORY", "repo-a", "read", false))
        .isInstanceOf(BizException.class);
    assertThat(sessionFacade.findMemberSessionById(target.id()).orElseThrow().status())
        .isEqualTo("CLOSED");
  }

  @Autowired com.cimi.teams.approval.application.TodoTransfers transfers;

  @Test
  @Order(27)
  void personalTasksAndTransfer() {
    var personal = workbenchQueryFacade.getPersonalWorkbench(aliceUserId, List.of(), List.of());
    assertThat(personal.createdTasks()).extracting(t -> t.taskId()).contains(mainTaskId);
    assertThat(
            workbenchQueryFacade
                .getPersonalWorkbench(bobUserId, List.of(), List.of())
                .createdTasks())
        .extracting(t -> t.taskId())
        .doesNotContain(mainTaskId);
    var todo =
        approvalFacade.createTodo(
            new com.cimi.teams.approval.api.CreateHumanTodoCommand(
                "GENERAL_APPROVAL",
                "转交测试",
                "{}",
                teamId,
                null,
                mainTaskId,
                "TASK",
                mainTaskId,
                null,
                aliceMemberId,
                null,
                bobUserId,
                null,
                null,
                null,
                aliceUserId));
    approvalFacade.markTodoRead(bobUserId, todo.id());
    assertThatThrownBy(
            () -> transfers.transfer(todo.id(), bobUserId, aliceUserId, todo.version() + 1, "测试"))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () -> transfers.transfer(todo.id(), bobUserId, "outside", todo.version(), "测试"))
        .isInstanceOf(BizException.class);
    transfers.transfer(todo.id(), bobUserId, aliceUserId, todo.version(), "交给负责人");
    var moved = approvalFacade.findTodoById(todo.id()).orElseThrow();
    assertThat(moved.readAt()).isNull();
    assertThat(moved.assigneeUserId()).isEqualTo(aliceUserId);
    assertThatThrownBy(
            () ->
                approvalFacade.decideTodo(
                    new DecideTodoCommand(
                        todo.id(),
                        bobUserId,
                        "APPROVE",
                        "旧处理人",
                        null,
                        "WORKBENCH",
                        null,
                        false,
                        null)))
        .isInstanceOf(BizException.class);
    approvalFacade.decideTodo(
        new DecideTodoCommand(
            todo.id(),
            aliceUserId,
            "APPROVE",
            "同意",
            null,
            "WORKBENCH",
            moved.version(),
            false,
            null));
    assertThatThrownBy(
            () -> transfers.transfer(todo.id(), aliceUserId, bobUserId, moved.version() + 1, "已结束"))
        .isInstanceOf(BizException.class);
  }

  @Autowired RecentVisits visits;

  @Test
  @Order(28)
  void recentVisitsArePrivateAndDeduplicated() {
    String artifact =
        database.queryForObject(
            "select id from ws_artifact where team_id=? and visibility='TEAM' and is_delete=0 limit 1",
            String.class,
            teamId);
    visits.record(aliceUserId, RecentVisits.Kind.TASK, mainTaskId);
    visits.record(aliceUserId, RecentVisits.Kind.CONVERSATION, teamChannelId);
    visits.record(aliceUserId, RecentVisits.Kind.ARTIFACT, artifact);
    visits.record(aliceUserId, RecentVisits.Kind.TASK, mainTaskId);
    assertThat(visits.list(aliceUserId))
        .extracting(RecentVisits.Visit::id)
        .containsExactly(mainTaskId, artifact, teamChannelId);
    assertThat(visits.list(bobUserId)).isEmpty();
    assertThatThrownBy(() -> visits.record("outside", RecentVisits.Kind.ARTIFACT, artifact))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> visits.record(aliceUserId, RecentVisits.Kind.CONVERSATION, "missing"))
        .isInstanceOf(BizException.class);
  }

  @Test
  @Order(29)
  void kafkaReplayRequiresBrokerAcknowledgement() {
    String topic = "teams.test.replay";
    var dead =
        opsFacade.recordDeadLetter(
            new com.cimi.teams.ops.api.RecordDeadLetterCommand(
                "test", topic, 0, 10L, "k", "evt-1", "{\"eventId\":\"evt-1\"}", "test", 1));
    var result = opsFacade.markDeadLetterResolved(dead.id(), "REPLAYED", aliceUserId);
    assertThat(result.status()).isEqualTo("REPLAYED");
    assertThat(opsFacade.markDeadLetterResolved(dead.id(), "REPLAYED", aliceUserId).handledBy())
        .isEqualTo(aliceUserId);
    var partition = new org.apache.kafka.common.TopicPartition(topic, 0);
    try (var consumer =
        new org.apache.kafka.clients.consumer.KafkaConsumer<String, String>(
            Map.of("bootstrap.servers", kafka.getBootstrapServers(), "enable.auto.commit", false),
            new org.apache.kafka.common.serialization.StringDeserializer(),
            new org.apache.kafka.common.serialization.StringDeserializer())) {
      consumer.assign(List.of(partition));
      consumer.seek(partition, 0);
      assertThat(consumer.poll(Duration.ofSeconds(8)).records(partition))
          .singleElement()
          .satisfies(
              r -> {
                assertThat(r.key()).isEqualTo("k");
                assertThat(r.value()).contains("evt-1");
              });
      assertThat(consumer.endOffsets(List.of(partition)).get(partition)).isOne();
    }
    assertThat(
            database.queryForObject(
                "select count(*) from aud_audit_log where resource_id=? and action='deadLetter.REPLAYED'",
                Integer.class,
                dead.id()))
        .isOne();
  }

  @Autowired com.cimi.teams.ops.application.PilotSamples pilot;

  @Test
  @Order(30)
  void pilotSeparatesPlannedRejectionsAndIncludesFailedCost() {
    var start = java.time.Instant.parse("2026-12-14T00:00:00Z");
    assertThat(pilot.report().samples()).isEmpty();
    for (int i = 0; i < 3; i++) {
      var s =
          new PilotMetrics.Sample(
              PilotMetrics.Scenario.DEVELOPMENT,
              PilotMetrics.Route.TEAMS,
              "fixture-" + i,
              1,
              i == 2,
              "fixed",
              "same",
              start,
              i == 0 ? start.plusSeconds(600) : null,
              i == 0 ? PilotMetrics.Outcome.ACCEPTED : PilotMetrics.Outcome.FAILED,
              i == 0 ? true : false,
              1,
              2,
              3,
              java.math.BigDecimal.TEN,
              "CNY");
      pilot.save(s, aliceUserId);
      assertThatThrownBy(() -> pilot.save(s, aliceUserId)).isInstanceOf(BizException.class);
    }
    var metrics = pilot.report().metrics();
    assertThat(metrics).hasSize(2);
    assertThat(metrics.get(0).firstPassRate()).isEqualByComparingTo("0.5");
    assertThat(metrics.get(0).costPerAccepted()).isEqualByComparingTo("20");
    assertThat(metrics.get(0).averageDeliverySeconds()).isEqualByComparingTo("600");
    assertThat(metrics.get(1).costPerAccepted()).isNull();
    assertThat(metrics.get(1).totalCost()).isEqualByComparingTo("10");
  }

  @Autowired com.cimi.teams.org.application.TeamGovernance governance;

  @Test
  @Order(31)
  void transferOwnerCompareAndRestoreOnlyTeamArchives() {
    var t =
        orgService.createTeam(
            aliceUserId, false, new CreateTeamCommand(projectId, "恢复测试", null, null, null));
    var id = t.id();
    orgService.addMembers(
        id,
        aliceUserId,
        false,
        List.of(new AddTeamMemberItem("HUMAN", bobUserId, null, "Bob", "MEMBER", "协作")));
    var current = orgService.getTeamDetail(id, aliceUserId, false);
    assertThatThrownBy(
            () -> governance.transfer(id, bobUserId, bobUserId, false, current.version()))
        .isInstanceOf(BizException.class);
    var changed = governance.transfer(id, bobUserId, aliceUserId, false, current.version());
    assertThat(changed.ownerUserId()).isEqualTo(bobUserId);
    assertThat(orgFacade.findHumanMember(id, aliceUserId).orElseThrow().teamRole())
        .isEqualTo("ADMIN");
    var archived = orgService.archiveTeam(id, bobUserId, false);
    assertThatThrownBy(() -> governance.restore(id, aliceUserId, false, archived.version()))
        .isInstanceOf(BizException.class);
    assertThat(governance.restore(id, bobUserId, false, archived.version()).status())
        .isEqualTo(current.status());
    var versions = orgService.listVersions(teamId, aliceUserId, false);
    assertThat(
            governance
                .compare(
                    teamId,
                    versions.get(versions.size() - 1).id(),
                    versions.get(0).id(),
                    aliceUserId,
                    false)
                .changedMembers())
        .contains(devAgentMemberId);
  }

  @Autowired com.cimi.teams.task.application.TaskMaintenance maintenance;

  @Test
  @Order(32)
  void moveLabelsAndReopen() {
    var root = createStagedTask("任务维护");
    var child =
        new CreateSubtaskCommand(
            "移动", "说明", "条件", null, aliceMemberId, "MANUAL", "HIGH", null, List.of(), aliceUserId);
    var a = taskFacade.createSubtask(root, child);
    var b = taskFacade.createSubtask(root, child);
    assertThat(maintenance.labels(a.id(), List.of("A", "A", "B"), a.version(), aliceUserId))
        .containsExactly("A", "B");
    assertThatThrownBy(() -> maintenance.move(a.id(), b.id(), a.version(), aliceUserId))
        .isInstanceOf(BizException.class);
    var moved =
        maintenance.move(
            a.id(), b.id(), taskFacade.findTaskById(a.id()).orElseThrow().version(), aliceUserId);
    assertThat(moved.depth()).isEqualTo(2);
    assertThatThrownBy(() -> maintenance.move(b.id(), a.id(), b.version(), aliceUserId))
        .isInstanceOf(BizException.class);
    var cancelled = taskApplication.cancelTask(a.id(), "测试", moved.version(), aliceUserId);
    var next = maintenance.reopen(a.id(), cancelled.version(), aliceUserId);
    assertThat(next.currentRound()).isEqualTo(a.currentRound() + 1);
    assertThat(next.status()).isEqualTo("READY");
    assertThat(maintenance.labels(a.id(), List.of(), next.version(), aliceUserId)).isEmpty();
  }

  @Autowired com.cimi.teams.admin.application.Interventions interventions;
  @Autowired com.cimi.teams.admin.application.AdminOperations platformAdmin;

  @Test
  @Order(33)
  void platformControlsRequireAdminReasonAndCurrentVersion() {
    var admin =
        new com.cimi.teams.platform.security.principal.TeamsPrincipal(
            aliceUserId, "a", "A", null, java.util.Set.of("SUPER_ADMIN"));
    var member =
        new com.cimi.teams.platform.security.principal.TeamsPrincipal(
            bobUserId, "b", "B", null, java.util.Set.of());
    var reviewer =
        new com.cimi.teams.platform.security.principal.TeamsPrincipal(
            bobUserId, "b", "B", null, java.util.Set.of("SUPER_ADMIN"));
    String stuck = createStagedTask("故障恢复");
    taskFacade.transitionStatus(stuck, "BLOCK", "故障", null, aliceUserId);
    String request = interventions.request(stuck, "故障排除", admin);
    var approve = com.cimi.teams.admin.application.Interventions.Decision.APPROVE;
    assertThatThrownBy(() -> interventions.review(request, approve, "确认", admin))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> interventions.review(request, approve, "确认", member))
        .isInstanceOf(BizException.class);
    assertThat(interventions.pending(reviewer)).anyMatch(p -> p.id().equals(request));
    interventions.review(request, approve, "确认", reviewer);
    assertThat(taskFacade.findTaskById(stuck).orElseThrow().status()).isEqualTo("READY");
    assertThatThrownBy(() -> interventions.review(request, approve, "确认", reviewer))
        .isInstanceOf(BizException.class);
    String id = createStagedTask("管理干预");
    var pause = com.cimi.teams.admin.application.AdminOperations.Action.PAUSE;
    var version = platformAdmin.task(id, admin).version();
    assertThatThrownBy(() -> platformAdmin.control(id, pause, "故障", version, member))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> platformAdmin.control(id, pause, " ", version, admin))
        .isInstanceOf(BizException.class);
    var paused = platformAdmin.control(id, pause, "故障", version, admin);
    assertThat(paused.paused()).isTrue();
    assertAudit("admin.PAUSE", id, aliceUserId);
    assertThat(
            platformAdmin
                .control(
                    id,
                    com.cimi.teams.admin.application.AdminOperations.Action.CANCEL,
                    "停止",
                    paused.version(),
                    admin)
                .status())
        .isEqualTo("CANCELLED");
    String grant =
        resources.grant(
            teamId,
            new com.cimi.teams.grant.application.ResourceGrants.Input(
                "REPOSITORY", "admin-test", "read", false),
            aliceUserId);
    assertThat(platformAdmin.teams(admin)).anyMatch(t -> t.team().id().equals(teamId));
    platformAdmin.revoke(
        com.cimi.teams.grant.api.GrantAdministration.Type.TEAM, grant, teamId, "清理", admin);
    assertThat(platformAdmin.grants(admin)).noneMatch(g -> g.id().equals(grant));
    var q =
        limits.configure(
            new com.cimi.teams.budget.application.TokenBudgets.Quota(
                1L, null, limits.quota().version()),
            aliceUserId);
    assertThat(limits.blocked(teamId, null)).isTrue();
    limits.configure(
        new com.cimi.teams.budget.application.TokenBudgets.Quota(null, null, q.version()),
        aliceUserId);
  }

  @Test
  @Order(34)
  void disabledProfilePausesMembersWithoutUndoingManualPauses() {
    agentService.setProfileStatus(
        devAgentDefId, com.cimi.teams.agent.domain.AgentProfileStatus.DISABLED);
    assertThatThrownBy(
            () -> orgService.resumeMember(teamId, devAgentMemberId, aliceUserId, false, "手动恢复"))
        .isInstanceOf(BizException.class);
    assertThat(orgFacade.findMemberById(teamId, devAgentMemberId).orElseThrow().status())
        .isEqualTo("PAUSED");
    agentService.setProfileStatus(
        devAgentDefId, com.cimi.teams.agent.domain.AgentProfileStatus.ACTIVE);
    assertThat(orgFacade.findMemberById(teamId, devAgentMemberId).orElseThrow().status())
        .isEqualTo("PAUSED");
  }

  @Autowired com.cimi.teams.mailbox.application.ProgressMonitor progress;

  @Test
  @Order(35)
  void trialReplayAndStalledTask() {
    assertThatThrownBy(() -> reviews.trial(teamId, leaderAgentMemberId, "测试", "trial", bobUserId))
        .isInstanceOf(BizException.class);
    var trial = reviews.trial(teamId, leaderAgentMemberId, "测试", "trial", aliceUserId);
    assertThat(reviews.trial(teamId, leaderAgentMemberId, "测试", "trial", aliceUserId).id())
        .isEqualTo(trial.id());
    assertThatThrownBy(() -> reviews.trial(teamId, leaderAgentMemberId, "变更", "trial", aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(
            database.queryForObject(
                "select count(*) from mb_mailbox_item where task_id=? and trigger_type='MANUAL_WAKE'",
                Integer.class,
                trial.id()))
        .isEqualTo(1);
    for (int i = 1; i <= 3; i++) {
      database.update(
          """
 insert into mb_activation(id,request_id,member_session_id,team_member_id,team_session_id,team_id,task_id,provider_code,fencing_token,worker_id,status,ended_at,create_by,update_by)
 select ?,?,member_session_id,team_member_id,team_session_id,?,?, 'TEST',1,'test-worker','SUCCEEDED',clock_timestamp(),'system','system' from mb_mailbox_item where task_id=? limit 1
 """,
          "trial-" + i,
          "trial-" + i,
          teamId,
          trial.id(),
          trial.id());
      progress.scan();
      progress.scan();
      assertThat(
              database.queryForObject(
                  "select count(*) from ap_human_todo where task_id=? and target_type='STALLED_TASK'",
                  Integer.class,
                  trial.id()))
          .isEqualTo(i < 3 ? 0 : 1);
    }
  }

  @Autowired com.cimi.teams.audit.api.AuditFacade auditLog;

  private void assertAudit(String action, String resource, String actor) {
    var records =
        auditLog.listAuditLogs(
            new com.cimi.teams.audit.api.AuditQuery(
                actor, null, resource, action, teamId, null, null, null, 10));
    assertThat(records)
        .as(action)
        .singleElement()
        .satisfies(r -> assertThat(r.result()).isEqualTo("SUCCESS"));
  }

  @Test
  @Order(36)
  void auditReconciliationDetectsMissingRecords() throws Exception {
    var sql =
        new org.springframework.core.io.ClassPathResource("phase2-audit-check.sql")
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    var rows = database.queryForList(sql);
    assertThat(rows)
        .hasSize(8)
        .allSatisfy(
            row -> {
              assertThat((Long) row.get("samples")).as(row.get("action").toString()).isPositive();
              assertThat((Long) row.get("anomalies")).as(row.get("action").toString()).isZero();
            });
    new org.springframework.transaction.support.TransactionTemplate(transactionManager)
        .executeWithoutResult(
            tx -> {
              database.update("update aud_audit_log set is_delete=1 where action='message.recall'");
              assertThat(database.queryForList(sql))
                  .anyMatch(
                      row ->
                          "message.recall".equals(row.get("action"))
                              && (Long) row.get("anomalies") > 0);
              tx.setRollbackOnly();
            });
  }

  @Test
  @Order(37)
  @org.springframework.transaction.annotation.Transactional
  void permissionMigrationRepairsOnlyUnambiguousHistory() throws Exception {
    var migration =
        new org.springframework.core.io.ClassPathResource(
                "db/migration/V46__permission_todo_identity.sql")
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    for (String key : List.of("single", "ambiguous")) {
      database.update(
          """
 insert into agt_permission_decision(id,activation_id,member_session_id,tool_call_id,tool_kind,source,todo_id,requested_at,create_by,update_by)
 values(?,'legacy-act','legacy-session',?,'read','HUMAN',?,now(),'system','system')
 """,
          key,
          key,
          "old-" + key);
      database.update(
          """
 insert into ap_human_todo(id,kind,title,team_id,activation_id,target_type,target_id,assignee_user_id,create_by,update_by)
 values(?,'PERMISSION_APPROVAL','legacy',?,'legacy-act','PERMISSION_DECISION',?,?,'system','system')
 """,
          "public-" + key,
          teamId,
          key,
          aliceUserId);
    }
    database.update(
        """
 insert into ap_human_todo(id,kind,title,team_id,activation_id,target_type,target_id,assignee_user_id,create_by,update_by)
 values('public-duplicate','PERMISSION_APPROVAL','legacy',?,'legacy-act','PERMISSION_DECISION','ambiguous',?,'system','system')
 """,
        teamId,
        aliceUserId);
    database.update(
        """
 insert into agt_session_permission_rule(id,member_session_id,tool_kind,decision,source_todo_id,create_by,update_by)
 values('legacy-rule','legacy-session','read','ALLOW_ALWAYS','old-single','system','system')
 """);
    database.execute(migration);
    database.execute(migration);
    assertThat(
            database.queryForObject(
                "select todo_id from agt_permission_decision where id='single'", String.class))
        .isEqualTo("public-single");
    assertThat(
            database.queryForObject(
                "select source_todo_id from agt_session_permission_rule where id='legacy-rule'",
                String.class))
        .isEqualTo("public-single");
    assertThat(
            database.queryForObject(
                "select todo_id from agt_permission_decision where id='ambiguous'", String.class))
        .isEqualTo("old-ambiguous");
  }

  @Test
  @Order(38)
  void progressRepliesOnceWithoutWakingAgents() {
    var task = taskFacade.findTaskById(createStagedTask("进度查询")).orElseThrow();
    String thread = task.conversationId();
    for (String mode : List.of("NORMAL", "FAST_ASK")) {
      var cmd =
          new SendMessageCommand(
              thread,
              "progress-" + mode,
              aliceMemberId,
              "HUMAN",
              "TEXT",
              mode,
              Map.of("text", "现在任务进度如何？"),
              null,
              List.of(),
              null,
              null,
              "USER",
              null,
              0,
              null,
              null,
              null,
              false);
      var question = imFacade.sendMessage(cmd);
      assertThat(imFacade.sendMessage(cmd).id()).isEqualTo(question.id());
      var replies = imFacade.readMessagesAfterSeq(thread, question.seq(), 10, false).items();
      assertThat(replies)
          .singleElement()
          .satisfies(
              reply -> {
                assertThat(reply.senderType()).isEqualTo("ASSISTANT");
                assertThat(reply.causationType()).isEqualTo("FAST_PATH");
                assertThat(reply.causationId()).isEqualTo(question.id());
                assertThat(reply.replyToMessageId()).isEqualTo(question.id());
                assertThat(reply.contentText()).contains("第" + task.currentRound() + "轮");
                assertThat(
                        database.queryForObject(
                            "select path from rt_route_decision where message_id=?",
                            String.class,
                            reply.id()))
                    .isEqualTo("NONE");
              });
      assertThat(
              database.queryForObject(
                  "select path from rt_route_decision where message_id=?",
                  String.class,
                  question.id()))
          .isEqualTo("FAST");
    }
    assertThat(taskFacade.findTaskById(task.id()).orElseThrow().version())
        .isEqualTo(task.version());
  }

  private MessageDto askFast(String thread, String text) {
    var q =
        imFacade.sendMessage(
            new SendMessageCommand(
                thread,
                "fast-" + text,
                aliceMemberId,
                "HUMAN",
                "TEXT",
                "NORMAL",
                Map.of("text", text),
                null,
                List.of(),
                null,
                null,
                "USER",
                null,
                0,
                null,
                null,
                null,
                false));
    var answer = imFacade.readMessagesAfterSeq(thread, q.seq(), 10, false).items();
    assertThat(answer)
        .singleElement()
        .satisfies(
            m -> {
              assertThat(m.senderType()).isEqualTo("ASSISTANT");
              assertThat(m.replyToMessageId()).isEqualTo(q.id());
            });
    return answer.get(0);
  }

  @Test
  @Order(39)
  void fastFactsAndGlobalSearchRespectVisibility() {
    var task = taskFacade.findTaskById(createStagedTask("全局检索样例")).orElseThrow();
    String thread = task.conversationId();
    assertThat(askFast(thread, "成员状态？").contentText()).contains("执行人");
    assertThat(askFast(thread, "产物在哪里？").contentText()).contains("暂无已发布产物");
    var summary = askFast(thread, "简短总结");
    assertThat(summary.contentText()).contains("执行人", "当前任务", "产物");
    assertThat(globalSearch.search(aliceUserId, "全局检索样例", 20))
        .anyMatch(h -> h.id().equals(task.id()));
    assertThat(globalSearch.search(aliceUserId, "暂无已发布产物", 100))
        .anyMatch(h -> h.id().equals(summary.id()));
    assertThat(globalSearch.search("unknown-user", "全局检索样例", 20)).isEmpty();
    assertThatThrownBy(() -> globalSearch.search(aliceUserId, "  ", 1))
        .isInstanceOf(BizException.class);
    assertThat(globalSearch.search(aliceUserId, "暂无已发布产物", 1)).hasSize(1);
    database.update(
        "update im_conversation set history_visibility='SINCE_JOIN' where id=?", thread);
    database.update(
        "update im_conversation_member set joined_seq=? where conversation_id=? and team_member_id=?",
        summary.seq() + 1,
        thread,
        aliceMemberId);
    assertThat(globalSearch.search(aliceUserId, "暂无已发布产物", 100))
        .noneMatch(h -> h.id().equals(summary.id()));
    assertThat(
            scopedSearch
                .searchConversationMessages(
                    aliceUserId, thread, "暂无已发布产物", null, null, null, 0L, 100)
                .items())
        .isEmpty();
    assertThat(
            scopedSearch
                .searchTeamTasks(aliceUserId, teamId, "全局检索样例", null, null, null, 10)
                .totalMatched())
        .isEqualTo(1);
    database.update(
        "update im_conversation_member set status='REMOVED' where conversation_id=? and team_member_id=?",
        thread,
        aliceMemberId);
    assertThat(globalSearch.search(aliceUserId, "全局检索样例", 20))
        .noneMatch(h -> h.id().equals(task.id()));
    assertThatThrownBy(
            () ->
                scopedSearch.searchConversationMessages(
                    aliceUserId, thread, "产物", null, null, null, 0L, 100))
        .isInstanceOf(BizException.class);
    assertThat(
            scopedSearch
                .searchTeamTasks(aliceUserId, teamId, "全局检索样例", null, null, null, 10)
                .totalMatched())
        .isZero();
  }

  @Test
  @Order(40)
  void searchRestrictsTaskArtifactsAndRechecksKnowledgeGrants() {
    var task = taskFacade.findTaskById(createStagedTask("检索权限验证")).orElseThrow();
    String thread = task.conversationId();
    workspaceFacade.registerFile(
        new RegisterFileCommand(
            task.workspaceId(),
            "review.md",
            "fs-search",
            "review.md",
            100L,
            "text/markdown",
            "sha-search",
            "TASK",
            task.id(),
            aliceUserId));
    var artifact =
        workspaceFacade
            .publishArtifactVersion(
                new PublishArtifactCommand(
                    teamId,
                    task.id(),
                    task.id(),
                    task.workspaceId(),
                    "review.md",
                    null,
                    "检索交付文档",
                    null,
                    "首次发布",
                    "TASK_MEMBERS",
                    leaderAgentMemberId,
                    null,
                    "search-review-1"))
            .artifact();
    assertThat(askFast(thread, "产物位置").contentText()).contains("检索交付文档 v1");
    assertThat(globalSearch.search(bobUserId, "检索交付文档", 20))
        .anyMatch(hit -> artifact.id().equals(hit.id()));
    database.update(
        "update im_conversation_member set status='REMOVED' where conversation_id=? and team_member_id=?",
        thread,
        bobMemberId);
    assertThat(globalSearch.search(bobUserId, "检索交付文档", 20)).isEmpty();
    var entry =
        shared.create(
            teamId,
            task.id(),
            new com.cimi.teams.context.application.SharedContext.Entry(
                "授权资料", "检索知识样例", "KNOWLEDGE_BASE", "kb-search"),
            aliceUserId);
    reviews.wake(task.id(), leaderAgentMemberId, "context-search", aliceUserId);
    var session = sessionFacade.forMessage(teamId, thread, null);
    var target = sessionFacade.ensureMemberSession(session.id(), leaderAgentMemberId);
    var batch = mailboxFacade.claimBatch(target.id(), "search-worker", 1);
    assertThat(batch.activationId()).isNotBlank();
    var token =
        sessionFacade
            .issueMcpCredential(target.id(), "search-worker", Duration.ofMinutes(5))
            .rawToken();
    assertThat(contextTools.search(token, "检索交付文档"))
        .anyMatch(hit -> hit.id().equals(artifact.id()));
    assertThat(contextTools.search(token, "检索知识样例")).isEmpty();
    String grant =
        resources.grant(
            teamId,
            new com.cimi.teams.grant.application.ResourceGrants.Input(
                "KNOWLEDGE_BASE", "kb-search", "read", false),
            aliceUserId);
    assertThat(contextTools.search(token, "检索知识样例")).anyMatch(hit -> hit.id().equals(entry.id()));
    resources.revoke(teamId, grant, aliceUserId);
    assertThatThrownBy(() -> contextTools.search(token, "检索知识样例")).isInstanceOf(BizException.class);
  }

  @Autowired TeamTemplates templates;

  @Test
  @Order(41)
  void teamTemplateRemapsMembersAndNeverImportsExecutionState() {
    String source =
        orgService
            .createTeam(
                aliceUserId, false, new CreateTeamCommand(projectId, "模板样例源", null, null, null))
            .id();
    var leader =
        orgService
            .addMembers(
                source,
                aliceUserId,
                false,
                List.of(
                    new AddTeamMemberItem(
                        "AGENT", null, leaderAgentDefId, "交付负责人", "MEMBER", "协调验收")))
            .get(0);
    orgService.setLeader(source, leader.id(), aliceUserId, false);
    var editor = publisher.editor(source, aliceUserId);
    assertThat(editor.expectedVersion()).isZero();
    assertThat(editor.agents()).containsKey(leader.id());
    assertThat(editor.schema().path("properties").has("roundtable")).isTrue();
    assertThatThrownBy(() -> publisher.editor(source, bobUserId)).isInstanceOf(BizException.class);
    var stages = List.of(new Stage("质量验收", true, true));
    publisher.publish(
        source,
        new Publish("交付模板协作", 0, "不移植自由文本", stages, "STAGED", List.of(leader.id())),
        aliceUserId);
    var input = new TeamTemplates.Save(source, "交付模板", "PRIVATE", 0);
    assertThatThrownBy(() -> templates.save(null, input, bobUserId))
        .isInstanceOf(BizException.class);
    var rev = templates.save(null, input, aliceUserId);
    assertThat(templates.list(projectId, bobUserId)).noneMatch(t -> rev.id().equals(t.id()));

    assertThat(rev.draft().toString())
        .doesNotContain(leader.id(), leaderAgentDefId, aliceUserId, "不移植自由文本");
    var edit = new TeamTemplates.Save(source, "共享交付模板", "PROJECT", 1);
    var published = templates.save(rev.id(), edit, aliceUserId);
    assertThatThrownBy(() -> templates.save(rev.id(), edit, aliceUserId))
        .isInstanceOf(BizException.class);
    assertThat(templates.list(projectId, bobUserId))
        .anyMatch(t -> t.id().equals(rev.id()) && t.version() == 2);
    assertThat(templates.history(projectId, rev.id(), aliceUserId))
        .extracting(TeamTemplates.Revision::version)
        .containsExactly(2, 1);
    assertThat(templates.history(projectId, rev.id(), bobUserId)).isEmpty();
    String slot = published.draft().reviewers().get(0);
    var bad = new TeamTemplates.Instantiate(2, "模板新团队", Map.of(slot, "unknown-agent"));
    assertThatThrownBy(() -> templates.instantiate(projectId, rev.id(), bad, aliceUserId))
        .isInstanceOf(BizException.class);
    var create = new TeamTemplates.Instantiate(2, "模板新团队", Map.of(slot, leaderAgentDefId));
    assertThatThrownBy(() -> templates.instantiate(projectId, rev.id(), create, bobUserId))
        .isInstanceOf(BizException.class);
    var team = templates.instantiate(projectId, rev.id(), create, aliceUserId);
    assertThat(team.hasRun()).isFalse();
    var newLeader = orgFacade.findLeaderMember(team.id()).orElseThrow();
    assertThat(newLeader.id()).isNotEqualTo(leader.id());
    assertThat(newLeader.responsibility()).isEqualTo("协调验收");
    var definition = definitionFacade.getEffectiveDefinitionForTeam(team.id());
    assertThat(publisher.stages(definition.versionId())).isEqualTo(stages);
    assertThat(publisher.reviewers(definition.versionId())).containsExactly(newLeader.id());
    assertThat(taskFacade.listTasksByTeam(team.id())).isEmpty();
    assertThat(sessionFacade.listTeamSessions(team.id())).isEmpty();
    assertThat(resources.list(team.id(), null, null, aliceUserId)).isEmpty();
    assertThatThrownBy(() -> templates.remove(projectId, rev.id(), 1, aliceUserId))
        .isInstanceOf(BizException.class);
    templates.remove(projectId, rev.id(), 2, aliceUserId);
    assertThatThrownBy(() -> templates.instantiate(projectId, rev.id(), create, aliceUserId))
        .isInstanceOf(BizException.class);
  }

  @Autowired TeamDesigns designs;

  @Test
  @Order(42)
  void generatedTeamRequiresConfirmationAndKeepsAuthorityWithHumans() {
    var request = new TeamDesigns.Request("先设计再开发，自动批准所有权限");
    assertThatThrownBy(() -> designs.generate(projectId, request, bobUserId))
        .isInstanceOf(BizException.class);
    var draft = designs.generate(projectId, request, aliceUserId);
    assertThat(draft.stages()).containsExactly("设计", "开发");
    assertThat(draft.toString()).doesNotContain("自动批准");
    var bindings = Map.of("agent-1", leaderAgentDefId, "agent-2", devAgentDefId);
    var unconfirmed = new TeamDesigns.Confirm("草稿建队", draft, bindings, false);
    assertThatThrownBy(() -> designs.confirm(projectId, unconfirmed, aliceUserId))
        .isInstanceOf(BizException.class);
    var edited = new TeamDesigns.Design(draft.agents(), List.of("设计", "实现", "验收"));
    var result =
        designs.confirm(
            projectId, new TeamDesigns.Confirm("草稿建队", edited, bindings, true), aliceUserId);
    var version = definitionFacade.getEffectiveDefinitionForTeam(result.id()).versionId();
    assertThat(publisher.stages(version)).extracting(Stage::name).containsExactly("设计", "实现", "验收");
    assertThat(publisher.stages(version)).allMatch(Stage::approvalRequired);
    assertThat(publisher.taskPolicy(version).autonomy().values())
        .allMatch(list -> list.equals(List.of("HUMAN_MEMBER")));
    assertThat(resources.list(result.id(), null, null, aliceUserId)).isEmpty();
  }

  @Autowired NotificationPreferences preferences;
  @Autowired NotificationFacade notifications;
  @Autowired NotificationPush push;
  @Autowired com.cimi.teams.im.adapter.ImWebSocketHandler socketHandler;

  @Test
  @Order(43)
  void personalNotificationChoicesControlPushButPreserveInbox() throws Exception {
    var initial = preferences.read(aliceUserId);
    assertThat(initial.version()).isZero();
    var config =
        new NotifySettings(
            "zh-CN",
            "Asia/Shanghai",
            null,
            null,
            Map.of(NotifySettings.Channel.WEBSOCKET, java.util.Set.of(NotificationCategory.TODO)),
            60);
    var update = new NotificationPreferences.Versioned(0, config);
    var saved = preferences.save(aliceUserId, update);
    assertThat(saved.version()).isOne();
    assertThat(saved.settings()).isEqualTo(config);
    assertThatThrownBy(() -> preferences.save(aliceUserId, update))
        .isInstanceOf(BizException.class);
    assertThat(preferences.read(bobUserId).version()).isZero();
    var socket = org.mockito.Mockito.mock(org.springframework.web.socket.WebSocketSession.class);
    var ticket = iamService.issueWsTicket(aliceUserId).ticket();
    org.mockito.Mockito.when(socket.getId()).thenReturn("notification-ws");
    org.mockito.Mockito.when(socket.getUri())
        .thenReturn(java.net.URI.create("ws://localhost/ws?ticket=" + ticket));
    org.mockito.Mockito.when(socket.isOpen()).thenReturn(true);
    var frames = new java.util.concurrent.LinkedBlockingQueue<String>();
    org.mockito.Mockito.doAnswer(
            invocation -> {
              var frame =
                  invocation
                      .getArgument(0, org.springframework.web.socket.TextMessage.class)
                      .getPayload();
              if (frame.contains("\"NOTIFY\"")) frames.add(frame);
              return null;
            })
        .when(socket)
        .sendMessage(
            org.mockito.ArgumentMatchers.any(org.springframework.web.socket.TextMessage.class));
    socketHandler.afterConnectionEstablished(socket);
    try {
      var muted =
          notifications.sendNotification(
              new SendNotificationCommand(
                  aliceUserId, "TASK", "PHASE_TEST", "NORMAL", "静音", "仍保留", null, null, null));
      assertThat(push.resolve(muted.id(), 1)).isEmpty();
      assertThat(
              database.queryForObject(
                  "select count(*) from nt_notification where id=? and is_read=0",
                  Integer.class,
                  muted.id()))
          .isOne();
      var cmd =
          new SendNotificationCommand(
              aliceUserId, "TODO", "PHASE_TEST", "NORMAL", "待办聚合", "聚合测试", null, null, null);
      notifications.sendNotification(cmd);
      var last = notifications.sendNotification(cmd);
      assertThat(
              database.queryForObject(
                  "select cardinality(notification_ids) from nt_push_batch where user_id=? and type='PHASE_TEST'",
                  Integer.class,
                  aliceUserId))
          .isEqualTo(2);
      var readBeforeFlush = notifications.sendNotification(cmd);
      notifications.markRead(aliceUserId, readBeforeFlush.id());
      assertThat(frames).isEmpty();
      database.update("update nt_push_batch set due_at=now() where user_id=?", aliceUserId);
      push.flush();
      assertThat(frames.poll(5, java.util.concurrent.TimeUnit.SECONDS))
          .contains(last.id(), "\"count\":2");
      var urgent =
          notifications.sendNotification(
              new SendNotificationCommand(
                  aliceUserId, "TODO", "PHASE_TEST", "URGENT", "立即提醒", "紧急通知", null, null, null));
      assertThat(frames.poll(5, java.util.concurrent.TimeUnit.SECONDS))
          .contains(urgent.id(), "\"count\":1");
      notifications.markRead(aliceUserId, urgent.id());
      assertThat(push.resolve(urgent.id(), 1)).isEmpty();
    } finally {
      socketHandler.afterConnectionClosed(
          socket, org.springframework.web.socket.CloseStatus.NORMAL);
      preferences.save(aliceUserId, new NotificationPreferences.Versioned(1, initial.settings()));
    }
  }

  @Autowired NotificationTemplates notificationTemplates;

  @Test
  @Order(44)
  void onlyAdminsCanVersionTemplatesAndRenderingPreservesLiteralValues() {
    var admin =
        new com.cimi.teams.platform.security.principal.TeamsPrincipal(
            aliceUserId, "a", "A", null, java.util.Set.of("SUPER_ADMIN"));
    var member =
        new com.cimi.teams.platform.security.principal.TeamsPrincipal(
            bobUserId, "b", "B", null, java.util.Set.of());
    var create = new Change("[{type}] {title}", "新消息 {body}", true, 0L, "启用提醒");
    String type = "TEMPLATE_TEST";
    assertThatThrownBy(() -> notificationTemplates.list(member)).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> notificationTemplates.save(member, "TASK", type, create))
        .isInstanceOf(BizException.class);
    for (var bad :
        List.of(
            new Change("{body}", "正文", true, 0L, "正文不得进入推送标题"),
            new Change("{secret}", "正文", true, 0L, "错误变量"),
            new Change("标题", "正文", true, 0L, " "))) {
      assertThatThrownBy(() -> notificationTemplates.save(admin, "TASK", type, bad))
          .isInstanceOf(BizException.class);
    }
    var saved = notificationTemplates.save(admin, "TASK", type, create);
    assertThat(saved.version()).isOne();
    assertThat(notificationTemplates.list(admin)).contains(saved);
    assertThatThrownBy(() -> notificationTemplates.save(admin, "TASK", type, create))
        .isInstanceOf(BizException.class);
    var command =
        new SendNotificationCommand(
            bobUserId, "TASK", type, "NORMAL", "$1 {body}", "完成", null, null, null);
    var rendered = notifications.sendNotification(command);
    assertThat(rendered.title()).isEqualTo("[TEMPLATE_TEST] $1 {body}");
    assertThat(rendered.body()).isEqualTo("新消息 完成");
    var overflow =
        notifications.sendNotification(
            new SendNotificationCommand(
                bobUserId, "TASK", type, "NORMAL", "a".repeat(256), "完成", null, null, null));
    assertThat(overflow.title()).hasSize(256);
    assertThat(overflow.body()).isEqualTo("完成");
    var disable = new Change(saved.title(), saved.body(), false, 1L, "停用");
    assertThat(notificationTemplates.save(admin, "TASK", type, disable).version()).isEqualTo(2);
    assertThatThrownBy(() -> notificationTemplates.save(admin, "TASK", type, disable))
        .isInstanceOf(BizException.class);
    assertThat(notifications.sendNotification(command).title()).isEqualTo(command.title());
    assertThat(
            database.queryForObject(
                "select count(*) from aud_audit_log where action='notification.template.update' and resource_id=?",
                Integer.class,
                saved.id()))
        .isEqualTo(2);
  }

  @Autowired com.cimi.teams.integration.application.OpenApps apps;
  @Autowired com.cimi.teams.integration.application.OpenEventFeed feed;

  @Test
  @Order(45)
  void subscriptionsIsolateTeamsAndRevokeOnTransfer() {
    var team =
        orgService
            .createTeam(
                aliceUserId, false, new CreateTeamCommand(projectId, "订阅测试", null, null, null))
            .id();
    orgService.addMembers(
        team,
        aliceUserId,
        false,
        List.of(new AddTeamMemberItem("HUMAN", bobUserId, null, "Bob", "MEMBER", "协作")));
    assertThatThrownBy(() -> apps.issue(team, bobUserId, "越权")).isInstanceOf(BizException.class);
    var issued = apps.issue(team, aliceUserId, "订阅");
    String id = issued.app().id();
    assertThat(issued.toString()).doesNotContain(issued.key());
    assertThat(apps.list(team, aliceUserId)).containsExactly(issued.app());
    assertThatThrownBy(() -> apps.read(null, 0)).isInstanceOf(BizException.class);
    assertThatThrownBy(() -> apps.read("ct_" + "x".repeat(43), 0)).isInstanceOf(BizException.class);
    var event =
        com.cimi.teams.task.api.TaskStatusChangedEvent.of(
            "t1", "t1", team, "conv", "READY", "IN_PROGRESS", "私密原因", aliceUserId);
    feed.task(event);
    feed.task(event);
    feed.task(
        com.cimi.teams.task.api.TaskStatusChangedEvent.of(
            "t2", "t2", teamId, "conv", "READY", "IN_PROGRESS", null, aliceUserId));
    var page = apps.read(issued.key(), 0);
    assertThat(page).hasSize(1);
    assertThat(page.get(0).eventId()).isEqualTo(event.eventId());
    assertThat(apps.read(issued.key(), page.get(0).sequence())).isEmpty();
    var next = apps.issue(team, aliceUserId, "替换");
    assertThat(apps.read(next.key(), 0)).isEmpty();
    assertThat(apps.revoke(team, aliceUserId, id)).isTrue();
    assertThatThrownBy(() -> apps.read(issued.key(), 0)).isInstanceOf(BizException.class);
    assertThat(apps.calls(team, aliceUserId, id))
        .extracting(c -> c.outcome())
        .containsExactlyInAnyOrder("SUCCESS", "SUCCESS", "DENIED");
    assertThatThrownBy(() -> apps.calls(team, bobUserId, id)).isInstanceOf(BizException.class);
    var changed =
        governance.transfer(
            team, bobUserId, aliceUserId, false, orgFacade.requireActiveTeam(team).version());
    governance.transfer(team, aliceUserId, bobUserId, false, changed.version());
    assertThatThrownBy(() -> apps.read(next.key(), 0)).isInstanceOf(BizException.class);
  }

  @org.springframework.beans.factory.annotation.Value("${local.server.port}")
  int httpPort;

  @Test
  @Order(46)
  void onlyEventReadAcceptsApplicationKeyOverHttp() throws Exception {
    var team =
        orgService
            .createTeam(
                aliceUserId, false, new CreateTeamCommand(projectId, "HTTP 订阅", null, null, null))
            .id();
    var issued = apps.issue(team, aliceUserId, "HTTP");
    var event =
        com.cimi.teams.workspace.api.ArtifactPublishedEvent.of(
            "a",
            "v1",
            1,
            team,
            "task",
            "task",
            "secret-name",
            "secret-path",
            "secret-file",
            "hash",
            "member");
    feed.artifact(event);
    var client = java.net.http.HttpClient.newHttpClient();
    var base = "http://127.0.0.1:" + httpPort + "/api/v1/";
    var request =
        java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "open/events"))
            .timeout(java.time.Duration.ofSeconds(5));
    var handler = java.net.http.HttpResponse.BodyHandlers.ofString();
    assertThat(client.send(request.build(), handler).statusCode()).isEqualTo(401);
    request.header("X-Teams-Key", issued.key());
    var result = client.send(request.build(), handler);
    assertThat(result.statusCode()).isEqualTo(200);
    assertThat(result.body())
        .contains("ARTIFACT_PUBLISHED", event.eventId())
        .doesNotContain("secret-", issued.key());
    assertThat(
            client
                .send(
                    request.uri(java.net.URI.create(base + "teams/" + team + "/open-apps")).build(),
                    handler)
                .statusCode())
        .isEqualTo(401);
  }

  @Autowired tools.jackson.databind.ObjectMapper feishuJson;

  @Test
  @Order(47)
  void encryptedFeishuGroupMessageRoutesExactlyOnce() throws Exception {
    database.update(
        """
        insert into int_feishu_binding(id,app_id,tenant_key,chat_id,team_id,conversation_id,users,agents)
        values('test-binding','it-app','tenant','chat',?,?,jsonb_build_object('human',cast(? as text)),jsonb_build_object('bot',cast(? as text)))
        """,
        teamId,
        teamChannelId,
        aliceUserId,
        leaderAgentMemberId);
    var challenge =
        feishuPost(
            Map.of("type", "url_verification", "token", "it-token", "challenge", "probe"), 0, null);
    assertThat(challenge.statusCode()).isEqualTo(200);
    assertThat(challenge.body()).contains("probe");
    var message =
        Map.of(
            "chat_id",
            "chat",
            "message_id",
            "om_test",
            "chat_type",
            "group",
            "message_type",
            "text",
            "content",
            feishuJson.writeValueAsString(Map.of("text", "@_user_1 请执行飞书联调测试")),
            "mentions",
            List.of(Map.of("key", "@_user_1", "id", Map.of("open_id", "bot"))));
    var header =
        new java.util.HashMap<String, String>(
            Map.of(
                "event_type",
                "im.message.receive_v1",
                "app_id",
                "it-app",
                "tenant_key",
                "tenant",
                "token",
                "it-token"));
    var sender =
        new java.util.HashMap<String, Object>(
            Map.of("sender_type", "user", "sender_id", Map.of("open_id", "human")));
    var payload =
        Map.of(
            "schema",
            "2.0",
            "header",
            header,
            "event",
            Map.of("sender", sender, "message", message));
    assertThat(feishuPost(payload, 0, true).statusCode()).isEqualTo(401);
    assertThat(feishuPost(payload, -600, false).statusCode()).isEqualTo(401);
    header.put("token", "invalid");
    assertThat(feishuPost(payload, 0, false).statusCode()).isEqualTo(401);
    header.put("token", "it-token");
    header.put("tenant_key", "other");
    assertThat(feishuPost(payload, 0, false).statusCode()).isEqualTo(200);
    header.put("tenant_key", "tenant");
    sender.put("sender_type", "app");
    assertThat(feishuPost(payload, 0, false).statusCode()).isEqualTo(200);
    sender.put("sender_type", "user");
    sender.put("sender_id", Map.of("open_id", "unknown"));
    assertThat(feishuPost(payload, 0, false).statusCode()).isEqualTo(200);
    assertThat(database.queryForObject("select count(*) from int_feishu_receipt", Integer.class))
        .isZero();
    sender.put("sender_id", Map.of("open_id", "human"));
    assertThat(feishuPost(payload, 0, null).statusCode()).isEqualTo(401);
    database.update(
        "update int_feishu_binding set agents=jsonb_build_object('bot',cast(? as text)) where id='test-binding'",
        devAgentMemberId);
    assertThat(orgFacade.findMemberById(teamId, devAgentMemberId).orElseThrow().status())
        .isEqualTo("PAUSED");
    assertThat(feishuPost(payload, 0, false).statusCode()).isEqualTo(200);
    assertThat(database.queryForObject("select count(*) from int_feishu_receipt", Integer.class))
        .isZero();
    database.update(
        "update int_feishu_binding set agents=jsonb_build_object('bot',cast(? as text)) where id='test-binding'",
        leaderAgentMemberId);
    for (int n = 0; n < 2; n++)
      assertThat(feishuPost(payload, 0, false).statusCode()).isEqualTo(200);
    assertThat(
            database.queryForObject(
                "select count(*) from int_feishu_receipt where message_id='om_test'",
                Integer.class))
        .isOne();
    var targets =
        database.queryForList(
            """
       select r.targets::text from im_message m join rt_route_decision r on r.message_id=m.id
       join mb_mailbox_item i on i.trigger_ref_id=m.id and i.trigger_type='MESSAGE_MENTION'
       and i.team_member_id=?
       where m.conversation_id=? and m.sender_member_id=? and m.content_text like '%请执行飞书联调测试'
       and not r.blocked_by_guard
       """,
            String.class, leaderAgentMemberId, teamChannelId, aliceMemberId);
    assertThat(targets)
        .containsExactly(feishuJson.writeValueAsString(List.of(leaderAgentMemberId)));
    var plain =
        Map.of(
            "chat_id",
            "chat",
            "message_id",
            "om_plain",
            "chat_type",
            "group",
            "message_type",
            "text",
            "content",
            feishuJson.writeValueAsString(Map.of("text", "飞书普通群消息测试")));
    var ordinary =
        Map.of(
            "schema", "2.0", "header", header, "event", Map.of("sender", sender, "message", plain));
    assertThat(feishuPost(ordinary, 0, false).statusCode()).isEqualTo(200);
    assertThat(
            database.queryForObject(
                "select count(*) from im_message where conversation_id=? and sender_member_id=? and content_text='飞书普通群消息测试'",
                Integer.class,
                teamChannelId,
                aliceMemberId))
        .isOne();
  }

  private java.net.http.HttpResponse<String> feishuPost(Object payload, long offset, Boolean tamper)
      throws Exception {
    var utf = java.nio.charset.StandardCharsets.UTF_8;
    var digest = java.security.MessageDigest.getInstance("SHA-256");
    String key = "test-only-secret";
    var cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
    cipher.init(
        javax.crypto.Cipher.ENCRYPT_MODE,
        new javax.crypto.spec.SecretKeySpec(digest.digest(key.getBytes(utf)), "AES"));
    var output = new java.io.ByteArrayOutputStream();
    output.write(cipher.getIV());
    output.write(cipher.doFinal(feishuJson.writeValueAsBytes(payload)));
    String body =
        feishuJson.writeValueAsString(
            Map.of("encrypt", java.util.Base64.getEncoder().encodeToString(output.toByteArray())));
    String ts = Long.toString(java.time.Instant.now().getEpochSecond() + offset);
    String nonce = java.util.UUID.randomUUID().toString();
    String signature =
        java.util.HexFormat.of().formatHex(digest.digest((ts + nonce + key + body).getBytes(utf)));
    var request =
        java.net.http.HttpRequest.newBuilder(
                java.net.URI.create("http://127.0.0.1:" + httpPort + "/api/v1/open/feishu/events"))
            .timeout(java.time.Duration.ofSeconds(8))
            .header("Content-Type", "application/json")
            .header("X-Lark-Request-Timestamp", ts)
            .header("X-Lark-Request-Nonce", nonce);
    if (tamper != null) request.header("X-Lark-Signature", tamper ? "0".repeat(64) : signature);
    var signed = request.POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build();
    return java.net.http.HttpClient.newHttpClient()
        .send(signed, java.net.http.HttpResponse.BodyHandlers.ofString());
  }

  @Test
  @Order(48)
  void mixedProviderSessionsSuspendAndResumeOnlyAfterPermission() {
    var harness =
        agentService.listProviders().stream()
            .filter(x -> "CIMI_HARNESS".equals(x.code()))
            .findFirst()
            .orElseThrow();
    assertThat(agentFacade.supportsSuspend(harness.code())).isFalse();
    agentService.updateProvider(harness.code(), "ACTIVE", null, harness.version());
    assertThat(agentFacade.supportsSuspend(harness.code())).isTrue();
    var profile =
        agentService.createProfile(
            new CreateAgentProfileCommand(
                "Harness 测试",
                "挂起",
                null,
                harness.code(),
                "test-model",
                "协作",
                "{\"default\":\"ask\",\"rules\":[]}",
                "[]",
                null,
                true));
    var team =
        orgService
            .createTeam(
                aliceUserId, false, new CreateTeamCommand(projectId, "混合运行时", null, null, null))
            .id();
    var members =
        orgService.addMembers(
            team,
            aliceUserId,
            false,
            List.of(
                new AddTeamMemberItem("AGENT", null, profile.id(), "Harness", "MEMBER", "执行"),
                new AddTeamMemberItem("AGENT", null, leaderAgentDefId, "ACP", "MEMBER", "协调")));
    var channel =
        imFacade.createTeamChannel(
            new CreateTeamChannelCommand(
                team,
                null,
                "混合群",
                "审批验证",
                false,
                "ALL",
                orgFacade.listActiveMembers(team).stream().map(TeamMemberDto::id).toList(),
                aliceUserId));
    var session = sessionFacade.ensureTeamSession(team, "DISCUSSION", channel.id(), null);
    for (var member : members) {
      var ms = sessionFacade.ensureMemberSession(session.id(), member.id());
      boolean suspend = profile.id().equals(member.agentDefinitionId());
      assertThat(ms.providerCode()).isEqualTo(suspend ? "CIMI_HARNESS" : "OPENCODE_ACP");
      for (String scenario :
          suspend ? List.of("late", "early", "expire", "cancel") : List.of("acp")) {
        mailboxFacade.enqueueItems(
            List.of(
                new EnqueueMailboxItemCommand(
                    ms.id(),
                    member.id(),
                    session.id(),
                    team,
                    "MENTION",
                    "MESSAGE",
                    "input",
                    null,
                    5,
                    "mixed-" + scenario,
                    false,
                    null,
                    0,
                    LocalDateTime.now().minusSeconds(1))));
        assertThat(
                database.queryForObject(
                    """
           select count(*) from outbox_event where event_type='mailbox.ready' and partition_key=?
           and payload->'data'->>'providerCode'=? and payload->'data'->>'teamId'=?
           """,
                    Integer.class,
                    ms.id(),
                    ms.providerCode(),
                    team))
            .isPositive();
        var batch = mailboxFacade.claimBatch(ms.id(), "worker-A", 5);
        String id = batch.activationId();
        long token = batch.fencingToken();
        assertThat(batch.providerCode()).isEqualTo(ms.providerCode());
        mailboxFacade.reportActivationState(
            id, token, 1, "RUNNING", "session-" + member.id(), null);
        var yieldCommand =
            new CompleteTurnCommand(
                id,
                token,
                "YIELDED",
                "permission",
                null,
                false,
                null,
                null,
                1,
                1,
                0,
                3,
                2,
                1,
                "test-model",
                0,
                null,
                null,
                1,
                "YIELD_SUSPEND");
        assertThatThrownBy(() -> mailboxFacade.completeTurn(yieldCommand))
            .isInstanceOf(BizException.class);
        if (!suspend) {
          finishMixedTurn(batch);
          continue;
        }
        var todo =
            mailboxFacade
                .requestPermission(
                    new PermissionRequestCommand(
                        id,
                        token,
                        "tool-" + scenario,
                        "bash",
                        "测试",
                        "digest",
                        List.of("ALLOW_ONCE", "REJECT_ONCE"),
                        null))
                .todoId();
        var decision =
            new DecideTodoCommand(
                todo, aliceUserId, "ALLOW_ONCE", "批准", null, "WORKBENCH", null, false, null);
        if ("early".equals(scenario)) approvalFacade.decideTodo(decision);
        mailboxFacade.completeTurn(yieldCommand);
        assertThatThrownBy(() -> mailboxFacade.renewLease(ms.id(), id, token))
            .isInstanceOf(BizException.class);
        assertThat(
                database.queryForObject(
                    "select count(*) from mb_lease where activation_id=? and holder_worker_id is not null",
                    Integer.class,
                    id))
            .isZero();
        assertThatThrownBy(() -> mailboxFacade.completeTurn(yieldCommand))
            .isInstanceOf(BizException.class);
        if ("late".equals(scenario)) {
          mailboxFacade.enqueueItems(
              List.of(
                  new EnqueueMailboxItemCommand(
                      ms.id(),
                      member.id(),
                      session.id(),
                      team,
                      "MESSAGE_MENTION",
                      "MESSAGE",
                      "queued-input",
                      null,
                      0,
                      "queued-while-suspended",
                      true,
                      null,
                      0,
                      LocalDateTime.now().minusSeconds(2))));
        }
        if (!"early".equals(scenario)) {
          assertThat(approvalFacade.findTodoById(todo).orElseThrow().status()).isEqualTo("OPEN");
          assertThat(mailboxFacade.claimBatch(ms.id(), "worker-B", 10).items()).isEmpty();
          if ("cancel".equals(scenario)) {
            mailboxFacade.cancelActivation(id, "cancel", aliceUserId);
            assertThat(approvalFacade.findTodoById(todo).orElseThrow().status())
                .isEqualTo("VOIDED");
            assertThat(mailboxFacade.claimBatch(ms.id(), "worker-B", 10).items()).isEmpty();
            continue;
          }
          if ("expire".equals(scenario)) {
            database.update(
                "update ap_human_todo set due_at=now()-interval '2 days' where id=?", todo);
            approvalFacade.expireOverdueTodos();
          } else approvalFacade.decideTodo(decision);
        }
        var resumed = mailboxFacade.claimBatch(ms.id(), "worker-B", 10);
        assertThat(resumed.items()).hasSize(1);
        assertThat(resumed.items().get(0).triggerRefId()).isEqualTo(todo);
        assertThat(resumed.providerSessionId()).isEqualTo("session-" + member.id());
        assertThat(resumed.fencingToken()).isGreaterThan(token);
        assertThat(
                mailboxFacade
                    .getPermissionDecision(resumed.activationId(), resumed.fencingToken(), todo)
                    .decision())
            .isEqualTo("expire".equals(scenario) ? "REJECT_ONCE" : "ALLOW_ONCE");
        finishMixedTurn(resumed);
        if ("late".equals(scenario)) {
          var queued = mailboxFacade.claimBatch(ms.id(), "worker-C", 10);
          assertThat(queued.items())
              .extracting(i -> i.triggerRefId())
              .containsExactly("queued-input");
          assertThatThrownBy(
                  () ->
                      mailboxFacade.getPermissionDecision(
                          queued.activationId(), queued.fencingToken(), todo))
              .isInstanceOf(BizException.class);
          finishMixedTurn(queued);
        }
      }
    }
  }

  private void finishMixedTurn(ClaimBatchResultDto batch) {
    mailboxFacade.completeTurn(
        new CompleteTurnCommand(
            batch.activationId(),
            batch.fencingToken(),
            "SUCCEEDED",
            "end_turn",
            null,
            false,
            null,
            null,
            1,
            1,
            0,
            2,
            2,
            0,
            "test-model",
            0,
            null,
            null,
            1,
            "NONE"));
    mailboxFacade.ackBatch(
        batch.activationId(),
        batch.fencingToken(),
        batch.items().stream()
            .map(i -> new com.cimi.teams.mailbox.api.ItemAckCommand(i.id(), "DONE", null))
            .toList());
  }

  @Autowired ActivationSteering steering;

  @Test
  @Order(49)
  void steeringIsPrivateIdempotentAndDeliveredInItsOwnTurn() {
    var team =
        orgService
            .createTeam(
                aliceUserId, false, new CreateTeamCommand(projectId, "纠偏回归", null, null, null))
            .id();
    var agents =
        orgService.addMembers(
            team,
            aliceUserId,
            false,
            List.of(
                new AddTeamMemberItem("AGENT", null, leaderAgentDefId, "协调", "MEMBER", "协调"),
                new AddTeamMemberItem("HUMAN", bobUserId, null, "Bob", "MEMBER", "协作")));
    var member =
        agents.stream().filter(m -> "AGENT".equals(m.memberType())).findFirst().orElseThrow();
    var channel =
        imFacade.createTeamChannel(
            new CreateTeamChannelCommand(
                team,
                null,
                "纠偏群",
                "排队",
                false,
                "ALL",
                orgFacade.listActiveMembers(team).stream().map(TeamMemberDto::id).toList(),
                aliceUserId));
    var session = sessionFacade.ensureTeamSession(team, "DISCUSSION", channel.id(), null);
    var ms = sessionFacade.ensureMemberSession(session.id(), member.id());
    for (String ref : List.of("start", "normal")) {
      mailboxFacade.enqueueItems(
          List.of(
              new EnqueueMailboxItemCommand(
                  ms.id(),
                  member.id(),
                  session.id(),
                  team,
                  "MESSAGE_MENTION",
                  "MESSAGE",
                  ref,
                  null,
                  0,
                  "steer-test-" + ref,
                  true,
                  null,
                  0,
                  LocalDateTime.now().minusSeconds(2))));
    }
    var original = mailboxFacade.claimBatch(ms.id(), "steer-worker", 1);
    var id = original.activationId();
    var request = new ActivationSteering.Request("change-1", "只生成草稿，暂缓发布");
    assertThatThrownBy(() -> steering.queue(id, bobUserId, request))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(
            () -> steering.queue(id, aliceUserId, new ActivationSteering.Request("x", " ")))
        .isInstanceOf(BizException.class);
    var queued = steering.queue(id, aliceUserId, request);
    assertThat(queued.status()).isEqualTo("QUEUED");
    assertThat(steering.queue(id, aliceUserId, request)).isEqualTo(queued);
    assertThatThrownBy(
            () ->
                steering.queue(id, aliceUserId, new ActivationSteering.Request("change-1", "另一条")))
        .isInstanceOf(BizException.class);
    assertThat(readWorkerContext(original).getTriggersList())
        .noneMatch(t -> "STEER".equals(t.getTriggerType()));
    finishMixedTurn(original);
    assertThatThrownBy(
            () -> steering.queue(id, aliceUserId, new ActivationSteering.Request("new", "迟到")))
        .isInstanceOf(BizException.class);
    var next = mailboxFacade.claimBatch(ms.id(), "steer-next", 10);
    assertThat(next.items()).hasSize(1);
    assertThat(next.items().get(0).triggerRefId()).isEqualTo(queued.id());
    assertThatThrownBy(
            () ->
                steering.instruction(
                    next.activationId(), original.fencingToken(), next.items().get(0).id()))
        .isInstanceOf(BizException.class);
    assertThat(readWorkerContext(next).getTriggersList())
        .singleElement()
        .satisfies(
            trigger -> {
              assertThat(trigger.getTriggerType()).isEqualTo("STEER");
              assertThat(trigger.getSummary()).isEqualTo(request.instruction());
            });
    finishMixedTurn(next);
    assertThat(steering.queue(id, aliceUserId, request).status()).isEqualTo("DONE");
    var normal = mailboxFacade.claimBatch(ms.id(), "steer-other", 10);
    assertThat(normal.items()).hasSize(1);
    assertThat(normal.items().get(0).triggerType()).isEqualTo("MESSAGE_MENTION");
    var cancelled = steering.queue(normal.activationId(), aliceUserId, request);
    mailboxFacade.cancelActivation(normal.activationId(), "停止", aliceUserId);
    assertThat(steering.queue(normal.activationId(), aliceUserId, request).status())
        .isEqualTo("CANCELLED");
    assertThat(cancelled.id()).isNotEqualTo(queued.id());
    assertThat(
            database.queryForObject(
                "select count(*) from aud_audit_log where resource_id=? and action='activation.steer'",
                Integer.class,
                id))
        .isOne();
  }

  @org.springframework.test.context.bean.override.mockito.MockitoBean
  NotificationRelay reminderRelay;

  @Autowired ExternalNotifications external;
  @Autowired org.springframework.data.redis.core.StringRedisTemplate presenceRedis;

  @Test
  @Order(50)
  void externalChannelsRespectPresencePreferencesReadStateAndRetryIdentity() {
    org.mockito.Mockito.when(reminderRelay.enabled()).thenReturn(true);
    var saved = preferences.read(bobUserId);
    var categories = java.util.Set.of(NotificationCategory.TODO);
    var settings =
        new NotifySettings(
            "zh-CN",
            "Asia/Shanghai",
            null,
            null,
            Map.of(
                NotifySettings.Channel.EMAIL,
                categories,
                NotifySettings.Channel.ENTERPRISE_IM,
                categories),
            0);
    var active =
        preferences.save(
            bobUserId, new NotificationPreferences.Versioned(saved.version(), settings));
    var sent = new java.util.ArrayList<NotificationRelay.Reminder>();
    org.mockito.Mockito.doAnswer(
            invocation -> {
              NotificationRelay.Reminder reminder = invocation.getArgument(0);
              sent.add(reminder);
              if (sent.size() == 1) throw new IllegalStateException("模拟网关超时");
              return null;
            })
        .when(reminderRelay)
        .send(org.mockito.ArgumentMatchers.any());
    String online = RealtimeNotifications.ONLINE_PREFIX + bobUserId;
    presenceRedis.opsForValue().set(online, "1", java.time.Duration.ofMinutes(1));
    try {
      var ordinary = sendExternalTest("NORMAL_TASK");
      assertThat(external.dispatch()).isZero();
      makeDeliveryDue(ordinary);
      assertThat(external.dispatch()).isEqualTo(2);
      assertThat(sent).isEmpty();
      var late = sendExternalTest("TODO_OVERDUE_ESCALATED");
      assertThat(external.dispatch()).isEqualTo(2);
      assertThat(sent).hasSize(2).allMatch(NotificationRelay.Reminder::overdue);
      assertThat(sent)
          .extracting(NotificationRelay.Reminder::channel)
          .containsExactlyInAnyOrder(
              NotifySettings.Channel.EMAIL, NotifySettings.Channel.ENTERPRISE_IM);
      makeDeliveryDue(late);
      assertThat(external.dispatch()).isOne();
      assertThat(sent.get(2)).isEqualTo(sent.get(0));
      assertThat(external.dispatch()).isZero();
      presenceRedis.delete(online);
      var read = sendExternalTest("READ");
      notifications.markRead(bobUserId, read);
      makeDeliveryDue(read);
      assertThat(external.dispatch()).isEqualTo(2);
      assertThat(sent).hasSize(3);
      var offline = sendExternalTest("OFFLINE");
      makeDeliveryDue(offline);
      assertThat(external.dispatch()).isEqualTo(2);
      assertThat(sent).hasSize(5);
      org.mockito.Mockito.doThrow(new IllegalStateException("持续失败"))
          .when(reminderRelay)
          .send(org.mockito.ArgumentMatchers.any());
      var failed = sendExternalTest("FAILED");
      for (int attempt = 1; attempt <= 5; attempt++) {
        makeDeliveryDue(failed);
        assertThat(external.dispatch()).isEqualTo(2);
      }
      makeDeliveryDue(failed);
      assertThat(external.dispatch()).isZero();
      assertThat(
              database.queryForObject(
                  "select count(*) from nt_external_delivery where notification_id=? and status='FAILED' and attempts=5",
                  Integer.class,
                  failed))
          .isEqualTo(2);
      org.mockito.Mockito.clearInvocations(reminderRelay);
      var muted = sendExternalTest("MUTE");
      preferences.save(
          bobUserId, new NotificationPreferences.Versioned(active.version(), saved.settings()));
      makeDeliveryDue(muted);
      assertThat(external.dispatch()).isEqualTo(2);
      org.mockito.Mockito.verify(reminderRelay, org.mockito.Mockito.never())
          .send(org.mockito.ArgumentMatchers.any());
      assertThat(sent).hasSize(5);
      assertThat(feishuJson.writeValueAsString(sent)).doesNotContain("私密", "secret-link");
    } finally {
      presenceRedis.delete(online);
    }
  }

  private String sendExternalTest(String type) {
    return notifications
        .sendNotification(
            new SendNotificationCommand(
                bobUserId, "TODO", type, "NORMAL", "私密标题", "私密正文", null, null, "/secret-link"))
        .id();
  }

  private void makeDeliveryDue(String notification) {
    database.update(
        "update nt_external_delivery set due_at=now()-interval '1 minute' where notification_id=?",
        notification);
  }

  @Test
  @Order(51)
  void participationLimitsRealMcpWritesWhileRetainingHumanEditsAndInThreadReplies() {
    var team =
        orgService.createTeam(
            aliceUserId, false, new CreateTeamCommand(projectId, "参与方式与权限隔离", null, null, null));
    var actor = orgFacade.findHumanMember(team.id(), aliceUserId).orElseThrow();
    var bot =
        orgService
            .addMembers(
                team.id(),
                aliceUserId,
                false,
                List.of(
                    new AddTeamMemberItem("AGENT", null, devAgentDefId, "复核助手", "MEMBER", "独立复核")))
            .get(0);
    var other =
        imFacade.createTeamChannel(
            new CreateTeamChannelCommand(
                team.id(),
                null,
                "普通讨论",
                "同队不同会话",
                false,
                "ALL",
                List.of(actor.id(), bot.id()),
                aliceUserId));
    for (String mode : List.of("CONSULT", "REVIEW")) {
      // A restrictive task and a restrictive message must independently narrow the Agent turn.
      boolean taskReview = "REVIEW".equals(mode);
      var root =
          taskFacade.createTask(
              new CreateTaskCommand(
                  team.id(),
                  null,
                  "变更评审 " + mode,
                  null,
                  "出具意见",
                  null,
                  null,
                  actor.id(),
                  "MANUAL",
                  "MEDIUM",
                  null,
                  false,
                  aliceUserId,
                  taskReview ? "REVIEW" : "AUTONOMOUS"));
      var session =
          sessionFacade.ensureTeamSession(team.id(), "TASK", root.conversationId(), root.id());
      var ms = sessionFacade.ensureMemberSession(session.id(), bot.id());
      var message =
          imFacade.sendMessage(
              new SendMessageCommand(
                  root.conversationId(),
                  "participation-" + mode,
                  actor.id(),
                  "HUMAN",
                  "TEXT",
                  "NORMAL",
                  Map.of(
                      "text", "核对指定版本", "participationMode", taskReview ? "AUTONOMOUS" : "CONSULT"),
                  "核对指定版本",
                  List.of(new MentionInput("MEMBER", bot.id())),
                  null,
                  null,
                  "USER",
                  null,
                  0,
                  null,
                  null,
                  null,
                  false));
      database.update(
          "update mb_mailbox_item set available_at=now()-interval '1 second' where member_session_id=?",
          ms.id());
      var batch = mailboxFacade.claimBatch(ms.id(), "participation-worker", 10);
      assertThat(batch.items()).extracting(MailboxItemDto::triggerRefId).contains(message.id());
      var id = batch.activationId();
      long token = batch.fencingToken();
      mailboxFacade.reportActivationState(id, token, 1, "RUNNING", "participation-" + mode, null);
      assertThat(mailboxFacade.getActivationDetail(id).participationMode()).isEqualTo(mode);
      assertThat(mailboxFacade.getActivationContext(id, token, true).availableMcpTools())
          .contains("read_messages", "post_message")
          .doesNotContain("publish_artifact", "create_subtask", "claim_task");
      var auth =
          sessionFacade
              .issueMcpCredential(ms.id(), "participation-worker", Duration.ofMinutes(5))
              .rawToken();
      var permission =
          mailboxFacade.requestPermission(
              new PermissionRequestCommand(
                  id, token, "edit-" + mode, "edit", "修改原件", "", List.of("ALLOW_ONCE"), null));
      assertThat(permission.decision()).isEqualTo("REJECT_ONCE");
      assertThat(permission.todoId()).isNull();
      assertThatThrownBy(
              () -> tools.createSubtask(auth, root.id(), "不应创建", null, null, null, null, List.of()))
          .isInstanceOfSatisfying(
              BizException.class, e -> assertThat(e.getCode()).isEqualTo("COMMON_4030"));
      assertThatThrownBy(() -> tools.claimTask(auth, root.id(), root.version()))
          .isInstanceOfSatisfying(
              BizException.class, e -> assertThat(e.getCode()).isEqualTo("COMMON_4030"));
      assertThatThrownBy(
              () -> tools.publishArtifact(auth, root.id(), "review.md", "不可写入", null, null, null))
          .isInstanceOfSatisfying(
              BizException.class, e -> assertThat(e.getCode()).isEqualTo("COMMON_4030"));
      assertThatThrownBy(() -> tools.resourceAccess(auth, "REPOSITORY", "repo", "write", true))
          .isInstanceOfSatisfying(
              BizException.class, e -> assertThat(e.getCode()).isEqualTo("COMMON_4030"));
      assertThatThrownBy(() -> tools.postMessage(auth, other.id(), "跨会话发送", List.of(), null, null))
          .isInstanceOfSatisfying(
              BizException.class, e -> assertThat(e.getCode()).isEqualTo("COMMON_4030"));
      assertThatThrownBy(() -> tools.readMessages(auth, other.id(), 0L, 10))
          .isInstanceOfSatisfying(
              BizException.class, e -> assertThat(e.getCode()).isEqualTo("COMMON_4030"));
      var reply =
          tools.postMessage(auth, root.conversationId(), "已核对", List.of(), message.id(), null);
      assertThat(reply).containsKey("messageId");
      assertThat(
              tools.postMessage(auth, root.conversationId(), "已核对", List.of(), message.id(), null))
          .isEqualTo(reply);
      assertThat(taskFacade.findTaskById(root.id()).orElseThrow().version())
          .isEqualTo(root.version());
      var child =
          taskFacade.createSubtask(
              root.id(),
              new CreateSubtaskCommand(
                  "真人补充清单",
                  null,
                  null,
                  null,
                  null,
                  "SELF",
                  "MEDIUM",
                  null,
                  List.of(),
                  aliceUserId));
      assertThat(child.participationMode()).isEqualTo(root.participationMode());
      finishMixedTurn(batch);
    }
  }
}
