package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.contracts.worker.v1.ActivationContext;
import com.cimi.teams.contracts.worker.v1.ContextServiceGrpc;
import com.cimi.teams.contracts.worker.v1.ConversationSummarySnapshot;
import com.cimi.teams.contracts.worker.v1.DeltaMessage;
import com.cimi.teams.contracts.worker.v1.GetActivationContextRequest;
import com.cimi.teams.contracts.worker.v1.MemberRoleInfo;
import com.cimi.teams.contracts.worker.v1.ReusedVerification;
import com.cimi.teams.contracts.worker.v1.ReworkContext;
import com.cimi.teams.contracts.worker.v1.TaskContextSnapshot;
import com.cimi.teams.contracts.worker.v1.TeamCollabSpec;
import com.cimi.teams.contracts.worker.v1.TeamMemberBrief;
import com.cimi.teams.contracts.worker.v1.TriggerItem;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessageMentionDto;
import com.cimi.teams.integration.api.ReworkReader;
import com.cimi.teams.mailbox.api.ActivationContextDto;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.MailboxItemDto;
import com.cimi.teams.mailbox.application.ActivationSteering;
import com.cimi.teams.org.api.TeamMemberDto;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

/** Worker gRPC {@code ContextService} 服务端实现（{@code GetActivationContext}）。 */
@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class ContextGrpcService extends ContextServiceGrpc.ContextServiceImplBase {

  private final ActivationSteering steering;
  private final ReworkReader reworks;
  private final ApprovalFacade approvals;
  private final MailboxFacade mailboxFacade;
  private final com.cimi.teams.task.api.HandoffReader handoffs;

  /**
   * 构造 Context gRPC 服务。
   *
   * @param mailboxFacade Mailbox 门面服务
   */
  public ContextGrpcService(
      MailboxFacade mailboxFacade,
      ApprovalFacade approvals,
      com.cimi.teams.task.api.HandoffReader handoffs,
      ReworkReader reworks,
      ActivationSteering steering) {
    this.steering = steering;
    this.reworks = reworks;
    this.approvals = approvals;
    this.handoffs = handoffs;
    this.mailboxFacade = mailboxFacade;
  }

  @Override
  public void getActivationContext(
      GetActivationContextRequest request, StreamObserver<ActivationContext> responseObserver) {
    GrpcSupport.executeUnary(
        responseObserver,
        () -> {
          ActivationContextDto ctx =
              mailboxFacade.getActivationContext(
                  request.getActivationId(),
                  request.getFencingToken(),
                  request.getForceBootstrap());
          ActivationContext.Builder builder =
              ActivationContext.newBuilder()
                  .setBootstrap(ctx.bootstrap())
                  .setConsumedSeqAfter(ctx.consumedSeqAfter())
                  .setPreviousTurnInterrupted(ctx.previousTurnInterrupted())
                  .setCollabSpec(
                      TeamCollabSpec.newBuilder()
                          .setTeamId(GrpcSupport.safe(ctx.teamId()))
                          .setTeamName(GrpcSupport.safe(ctx.teamName()))
                          .setConversationId(GrpcSupport.safe(ctx.conversationId()))
                          .setResponseMode(GrpcSupport.safe(ctx.responseMode()))
                          .setInstructionsMarkdown(GrpcSupport.safe(ctx.instructionsMarkdown()))
                          .addAllAvailableMcpTools(ctx.availableMcpTools())
                          .build());

          if (ctx.member() != null) {
            MemberRoleInfo.Builder roleBuilder =
                MemberRoleInfo.newBuilder()
                    .setMemberId(GrpcSupport.safe(ctx.member().id()))
                    .setDisplayName(GrpcSupport.safe(ctx.member().displayName()))
                    .setIsLeader(ctx.member().leader())
                    .setResponsibility(GrpcSupport.safe(ctx.member().responsibility()));
            if (ctx.teammates() != null) {
              for (TeamMemberDto mate : ctx.teammates()) {
                roleBuilder.addTeammates(
                    TeamMemberBrief.newBuilder()
                        .setMemberId(GrpcSupport.safe(mate.id()))
                        .setDisplayName(GrpcSupport.safe(mate.displayName()))
                        .setMemberType(GrpcSupport.safe(mate.memberType()))
                        .setIsLeader(mate.leader())
                        .setResponsibility(GrpcSupport.safe(mate.responsibility()))
                        .build());
              }
            }
            builder.setMemberRole(roleBuilder.build());
          }

          if (ctx.task() != null) {
            var snapshot =
                TaskContextSnapshot.newBuilder()
                    .setTaskId(GrpcSupport.safe(ctx.task().id()))
                    .setRootTaskId(GrpcSupport.safe(ctx.task().rootId()))
                    .setTitle(GrpcSupport.safe(ctx.task().title()))
                    .setCoordination(GrpcSupport.safe(ctx.task().coordination()))
                    .setDescription(GrpcSupport.safe(ctx.task().description()))
                    .setCompletionCriteria(GrpcSupport.safe(ctx.task().completionCriteria()))
                    .setStatus(GrpcSupport.safe(ctx.task().status()))
                    .setPriority(GrpcSupport.safe(ctx.task().priority()))
                    .setAcceptanceMode(GrpcSupport.safe(ctx.task().acceptanceMode()));
            if (ctx.member() != null)
              handoffs
                  .latestFor(ctx.task().id(), ctx.member().id())
                  .ifPresent(
                      h ->
                          snapshot
                              .setHandoffSummary(h.summary())
                              .setHandoffProgress(h.progress())
                              .addAllHandoffArtifactVersionIds(h.artifactVersions()));
            if (ctx.member() != null
                && ctx.teamId() != null
                && ctx.teamId().equals(ctx.member().teamId())
                && ctx.teamId().equals(ctx.task().teamId())
                && ctx.task().id().equals(ctx.task().rootId())
                && ctx.conversationId() != null
                && ctx.conversationId().equals(ctx.task().conversationId())) {
              reworks
                  .forTask(ctx.teamId(), ctx.task().id())
                  .ifPresent(
                      plan -> {
                        var rework =
                            ReworkContext.newBuilder()
                                .setSourceLinkId(plan.sourceLinkId())
                                .addAllAffectedVersionIds(plan.affectedVersionIds());
                        for (var ref : plan.verifications()) {
                          rework.addReusedVerifications(
                              ReusedVerification.newBuilder()
                                  .setVerificationId(ref.id())
                                  .addAllInputVersionIds(ref.inputs()));
                        }
                        snapshot.setRework(rework);
                      });
            }
            builder.setTask(snapshot.build());
          }

          if (ctx.deltaMessages() != null) {
            for (MessageDto msg : ctx.deltaMessages()) {
              DeltaMessage.Builder dm =
                  DeltaMessage.newBuilder()
                      .setMessageId(GrpcSupport.safe(msg.id()))
                      .setSeq(msg.seq())
                      .setSenderMemberId(GrpcSupport.safe(msg.senderMemberId()))
                      .setSenderType(GrpcSupport.safe(msg.senderType()))
                      .setInteractionMode(GrpcSupport.safe(msg.interactionMode()))
                      .setText(GrpcSupport.safe(msg.contentText()))
                      .setReplyToMessageId(GrpcSupport.safe(msg.replyToMessageId()))
                      .setCreatedAt(GrpcSupport.toTimestamp(msg.createTime()));
              if (msg.mentions() != null) {
                for (MessageMentionDto mention : msg.mentions()) {
                  if (mention.targetMemberId() != null) {
                    dm.addMentionedMemberIds(mention.targetMemberId());
                  }
                }
              }
              builder.addDeltaMessages(dm.build());
            }
          }

          if (ctx.triggers() != null) {
            for (MailboxItemDto item : ctx.triggers()) {
              var trigger =
                  TriggerItem.newBuilder()
                      .setItemId(GrpcSupport.safe(item.id()))
                      .setTriggerType(GrpcSupport.safe(item.triggerType()))
                      .setRefType(GrpcSupport.safe(item.triggerRefType()))
                      .setRefId(GrpcSupport.safe(item.triggerRefId()))
                      .setTaskId(GrpcSupport.safe(item.taskId()));
              if ("STEER".equals(item.triggerType())) {
                trigger.setSummary(
                    steering.instruction(
                        request.getActivationId(), request.getFencingToken(), item.id()));
              }
              if ("VERIFICATION".equals(item.triggerRefType())) {
                approvals
                    .findPendingVerification(ctx.teamId(), item.triggerRefId())
                    .filter(r -> r.taskId().equals(item.taskId()))
                    .ifPresent(
                        r ->
                            trigger
                                .addAllVerificationArtifactVersionIds(r.artifactVersionIds())
                                .setVerificationRound(r.round()));
              }
              builder.addTriggers(trigger);
            }
          }

          if (ctx.latestSummary() != null) {
            builder.setLatestSummary(
                ConversationSummarySnapshot.newBuilder()
                    .setCoveredToSeq(ctx.latestSummary().toSeq())
                    .setSummaryText(GrpcSupport.safe(ctx.latestSummary().summary()))
                    .build());
          }

          return builder.build();
        });
  }
}
