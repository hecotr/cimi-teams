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
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.Stage;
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
import com.cimi.teams.ops.api.OpsFacade;
import com.cimi.teams.ops.api.OpsHealthSummaryDto;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.org.application.AddTeamMemberItem;
import com.cimi.teams.org.application.CreateTeamCommand;
import com.cimi.teams.org.application.OrgApplicationService;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.project.api.ProjectFacade;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.project.application.AddProjectMemberItem;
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
@SpringBootTest(classes = TeamsApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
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

  @Autowired IamFacade iamFacade;
  @Autowired IamApplicationService iamService;
  @Autowired ProjectFacade projectFacade;
  @Autowired ProjectApplicationService projectService;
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

    projectService.addMembers(
        projectId, aliceUserId, false, List.of(new AddProjectMemberItem(bobUserId, "MEMBER")));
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
    assertThatThrownBy(
            () -> sessionFacade.validateMcpCredential(mcpCred.rawToken(), "worker-smoke-1"))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getCode())
        .isEqualTo("MCP_4031");

    // 4. 工具权限评估（bash -> ASK）触发 PERMISSION_APPROVAL 待办 -> 真人批准 -> 重复决定抛 TODO_4091
    PermissionRequestResultDto permResult =
        mailboxFacade.requestPermission(
            new PermissionRequestCommand(
                activationId,
                fencingToken,
                "tool-call-bash-001",
                "bash",
                "运行 mvn test",
                "sha256:mvn-test",
                List.of("ALLOW_ONCE", "ALLOW_ALWAYS", "REJECT_ONCE", "REJECT_ALWAYS"),
                "bash:mvn*"));
    assertThat(permResult.status()).isEqualTo("PENDING");
    assertThat(permResult.todoId()).isNotBlank();

    HumanTodoDto decidedPermTodo =
        approvalFacade.decideTodo(
            new DecideTodoCommand(
                permResult.todoId(),
                aliceUserId,
                "ALLOW_ONCE",
                "允许执行单测命令",
                null,
                "WORKBENCH",
                null,
                false,
                null));
    assertThat(decidedPermTodo.status()).isEqualTo("DECIDED");

    PermissionDecisionQueryResultDto queriedPerm =
        mailboxFacade.getPermissionDecision(activationId, fencingToken, permResult.todoId());
    assertThat(queriedPerm.status()).isEqualTo("DECIDED");
    assertThat(queriedPerm.decision()).isEqualTo("ALLOW_ONCE");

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
    database.update(
        "update mb_review_subscription set expires_at=now()-interval '1 second' where task_id=?",
        task.id());
    reviews.onReview(event);
    assertThat(reviewCount(task.id())).isEqualTo(1);
    reviews.subscribe(task.id(), leaderAgentMemberId, until, aliceUserId);
    reviews.cancel(task.id(), leaderAgentMemberId, aliceUserId);
    reviews.onReview(event);
    assertThat(reviewCount(task.id())).isEqualTo(1);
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
    mailboxFacade.enqueueItems(List.of(item));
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
    assertThat(mailboxFacade.claimBatch(member.id(), "budget-worker", 1).isEmpty()).isFalse();
  }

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
    delegations.revoke(grant, bobUserId);
    delegations.revoke(grant, bobUserId);
    assertThat(delegations.active(grant, taskId, devAgentMemberId, "orders", "read", bobUserId))
        .isFalse();
    assertThatThrownBy(
            () -> sessionFacade.validateMcpCredential(token.rawToken(), "delegate-worker"))
        .isInstanceOf(BizException.class);
    assertThat(sessionFacade.findMemberSessionById(dev.id()).orElseThrow().status())
        .isEqualTo("CLOSED");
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

  @Autowired com.cimi.teams.integration.application.PackService pack;

  @Test
  @Order(14)
  void packDelegationAndRejectionReplay() {
    var request =
        new com.cimi.teams.integration.application.PackService.Request(
            "PACK01", "business-1", "delegate-1", teamId, "交付订单报告");
    var link = pack.delegate(request, aliceUserId);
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
    pack.control(
        link.id(),
        com.cimi.teams.integration.application.PackService.Control.RESUME,
        null,
        paused.taskVersion(),
        aliceUserId);
    var task = taskFacade.findTaskById(link.taskId()).orElseThrow();
    assertThat(sessionFacade.findTeamSessionById(link.sessionId()).orElseThrow().rootTaskId())
        .isEqualTo(task.id());
    workspaceFacade.registerFile(
        new RegisterFileCommand(
            task.workspaceId(),
            "report.md",
            "pack-file",
            "report.md",
            42L,
            "text/markdown",
            "pack-hash",
            "TASK",
            task.id(),
            aliceUserId));
    var published =
        workspaceFacade.publishArtifactVersion(
            new PublishArtifactCommand(
                teamId,
                task.id(),
                task.id(),
                task.workspaceId(),
                "report.md",
                null,
                "订单报告",
                null,
                null,
                "TEAM",
                aliceMemberId,
                null,
                "pack-artifact-1"));
    String version = published.version().id();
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
        new com.cimi.teams.task.api.SubmitTaskCommand(List.of(version), "内部交付", null, aliceUserId));
    var result = pack.decide(link.id(), reject, aliceUserId);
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
    reviews.setEnabled(id, devAgentMemberId, false, aliceUserId);
    assertThat(reviews.list(id, aliceUserId).get(0).enabled()).isFalse();
    taskApplication.submitTask(
        id,
        new com.cimi.teams.task.api.SubmitTaskCommand(List.of(reportV2), "验收", null, aliceUserId));
    assertThat(reviewCount(id)).isZero();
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
}
