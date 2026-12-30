package com.cimi.teams.im.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.ConversationMemberDto;
import com.cimi.teams.im.api.CreateTaskThreadCommand;
import com.cimi.teams.im.api.CreateTeamChannelCommand;
import com.cimi.teams.im.api.UnreadSummaryDto;
import com.cimi.teams.im.domain.ConversationMemberStatus;
import com.cimi.teams.im.domain.ConversationStatus;
import com.cimi.teams.im.domain.ConversationType;
import com.cimi.teams.im.domain.HistoryVisibility;
import com.cimi.teams.im.domain.ResponseMode;
import com.cimi.teams.im.domain.UnreadCalculator;
import com.cimi.teams.im.domain.UnreadCount;
import com.cimi.teams.im.infrastructure.ConversationEntity;
import com.cimi.teams.im.infrastructure.ConversationMapper;
import com.cimi.teams.im.infrastructure.ConversationMemberEntity;
import com.cimi.teams.im.infrastructure.ConversationMemberMapper;
import com.cimi.teams.im.infrastructure.MessageMentionEntity;
import com.cimi.teams.im.infrastructure.MessageMentionMapper;
import com.cimi.teams.im.infrastructure.ReadCursorEntity;
import com.cimi.teams.im.infrastructure.ReadCursorMapper;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会话生命周期、成员管理与已读未读应用服务（IM-001~005、007、008、010、011、015、032）。
 *
 * <p>严格落实：
 *
 * <ul>
 *   <li>R9：成员加入初始化游标为 {@code joined_seq}；客户端上报已读按 {@code LEAST(GREATEST(old, reported), lastSeq)}
 *       钳位并向本人其他在线端推 {@code UNREAD}。
 *   <li>R11：成员列表返回 {@code joinedSeq}。
 *   <li>R14：成员重入复用原记录，{@code SINCE_JOIN} 会话同步重置 {@code joined_seq} 与 {@code last_read_seq} 为当前
 *       {@code last_seq}；归档/取消归档广播 {@code CONV_UPDATED{fields:["status"]}}。
 * </ul>
 */
@Service
public class ImConversationService {

  private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
  private static final Set<String> ADMIN_TEAM_ROLES = Set.of("OWNER", "ADMIN");

  private final ConversationMapper conversationMapper;
  private final ConversationMemberMapper memberMapper;
  private final ReadCursorMapper readCursorMapper;
  private final MessageMentionMapper mentionMapper;
  private final OrgFacade orgFacade;
  private final ObjectProvider<WsSessionPushPort> wsPushPortProvider;
  private final WsSessionPushPort directWsPushPort;

  /**
   * Spring 自动装配构造器（非 GATEWAY 角色下 {@link WsSessionPushPort} 可选，延迟解析避免循环依赖）。
   *
   * @param conversationMapper 会话 Mapper
   * @param memberMapper 会话成员 Mapper
   * @param readCursorMapper 已读游标 Mapper
   * @param mentionMapper 提及 Mapper
   * @param orgFacade 团队模块门面
   * @param wsPushPortProvider 可选 WebSocket 推送端口
   */
  @Autowired
  public ImConversationService(
      ConversationMapper conversationMapper,
      ConversationMemberMapper memberMapper,
      ReadCursorMapper readCursorMapper,
      MessageMentionMapper mentionMapper,
      OrgFacade orgFacade,
      ObjectProvider<WsSessionPushPort> wsPushPortProvider) {
    this.conversationMapper =
        Objects.requireNonNull(conversationMapper, "conversationMapper must not be null");
    this.memberMapper = Objects.requireNonNull(memberMapper, "memberMapper must not be null");
    this.readCursorMapper =
        Objects.requireNonNull(readCursorMapper, "readCursorMapper must not be null");
    this.mentionMapper = Objects.requireNonNull(mentionMapper, "mentionMapper must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.wsPushPortProvider = wsPushPortProvider;
    this.directWsPushPort = null;
  }

  /**
   * 单元测试友好构造器。
   *
   * @param conversationMapper 会话 Mapper
   * @param memberMapper 会话成员 Mapper
   * @param readCursorMapper 已读游标 Mapper
   * @param mentionMapper 提及 Mapper
   * @param orgFacade 团队模块门面
   * @param wsPushPort WebSocket 推送端口（可为 {@code null}）
   */
  public ImConversationService(
      ConversationMapper conversationMapper,
      ConversationMemberMapper memberMapper,
      ReadCursorMapper readCursorMapper,
      MessageMentionMapper mentionMapper,
      OrgFacade orgFacade,
      WsSessionPushPort wsPushPort) {
    this.conversationMapper =
        Objects.requireNonNull(conversationMapper, "conversationMapper must not be null");
    this.memberMapper = Objects.requireNonNull(memberMapper, "memberMapper must not be null");
    this.readCursorMapper =
        Objects.requireNonNull(readCursorMapper, "readCursorMapper must not be null");
    this.mentionMapper = Objects.requireNonNull(mentionMapper, "mentionMapper must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.wsPushPortProvider = null;
    this.directWsPushPort = wsPushPort;
  }

  private WsSessionPushPort wsPushPort() {
    if (directWsPushPort != null) {
      return directWsPushPort;
    }
    return wsPushPortProvider == null ? null : wsPushPortProvider.getIfAvailable();
  }

  /**
   * 创建团队群组（默认群组或主题群组，IM-001）。
   *
   * @param command 创建团队群组命令
   * @return 新建会话 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public ConversationDto createTeamChannel(CreateTeamChannelCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    orgFacade.requireActiveTeam(command.teamId());
    if (command.name() == null || command.name().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "会话名称不能为空");
    }

    HistoryVisibility visibility =
        (command.historyVisibility() == null || command.historyVisibility().isBlank())
            ? HistoryVisibility.ALL
            : HistoryVisibility.parse(command.historyVisibility());

    ConversationEntity entity = new ConversationEntity();
    entity.setId(IdGenerator.nextId());
    entity.setTeamId(command.teamId());
    entity.setTeamSessionId(
        command.teamSessionId() == null || command.teamSessionId().isBlank()
            ? IdGenerator.nextId()
            : command.teamSessionId());
    entity.setType(ConversationType.TEAM_CHANNEL.name());
    entity.setName(command.name().trim());
    entity.setDescription(command.description());
    entity.setIsDefault(command.defaultChannel());
    entity.setStatus(ConversationStatus.ACTIVE.name());
    entity.setResponseMode(ResponseMode.MENTION_ONLY.name());
    entity.setAgentsCanRead(true);
    entity.setHistoryVisibility(visibility.name());
    entity.setLastSeq(0L);
    entity.setVersion(0);
    conversationMapper.insert(entity);

    List<TeamMemberDto> membersToJoin =
        resolveInitialMembers(command.teamId(), command.memberIds());
    LocalDateTime now = nowShanghai();
    for (TeamMemberDto teamMember : membersToJoin) {
      insertNewConversationMember(entity.getId(), teamMember, 0L, now);
    }
    return toDto(entity, new UnreadCount(0, false), new UnreadCount(0, false));
  }

  /**
   * 创建任务会话（{@code TASK_THREAD}，IM-002）。
   *
   * @param command 创建任务会话命令
   * @return 新建会话 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public ConversationDto createTaskThread(CreateTaskThreadCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    orgFacade.requireActiveTeam(command.teamId());
    if (command.name() == null || command.name().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "任务会话名称不能为空");
    }

    ConversationEntity entity = new ConversationEntity();
    entity.setId(IdGenerator.nextId());
    entity.setTeamId(command.teamId());
    entity.setTeamSessionId(
        command.teamSessionId() == null || command.teamSessionId().isBlank()
            ? IdGenerator.nextId()
            : command.teamSessionId());
    entity.setType(ConversationType.TASK_THREAD.name());
    entity.setName(command.name().trim());
    entity.setDescription(command.description());
    entity.setIsDefault(false);
    entity.setStatus(ConversationStatus.ACTIVE.name());
    entity.setResponseMode(ResponseMode.LEADER_MANAGED.name());
    entity.setAgentsCanRead(true);
    entity.setHistoryVisibility(HistoryVisibility.ALL.name());
    entity.setLastSeq(0L);
    entity.setVersion(0);
    conversationMapper.insert(entity);

    List<TeamMemberDto> membersToJoin =
        resolveInitialMembers(command.teamId(), command.memberIds());
    LocalDateTime now = nowShanghai();
    for (TeamMemberDto teamMember : membersToJoin) {
      insertNewConversationMember(entity.getId(), teamMember, 0L, now);
    }
    return toDto(entity, new UnreadCount(0, false), new UnreadCount(0, false));
  }

  /**
   * 查询当前用户参与的会话列表，按最后消息时间倒序并附带 99 规则未读数（IM-003）。
   *
   * @param userId 当前用户 ID
   * @param teamId 可选团队过滤
   * @param type 可选会话类型过滤
   * @param status 可选会话状态过滤（默认 {@code ACTIVE}）
   * @return 会话列表
   */
  public List<ConversationDto> listMyConversations(
      String userId, String teamId, String type, String status) {
    List<ConversationMemberEntity> memberships =
        memberMapper.selectList(
            new LambdaQueryWrapper<ConversationMemberEntity>()
                .eq(ConversationMemberEntity::getUserId, userId)
                .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name()));
    if (memberships.isEmpty()) {
      return List.of();
    }

    String targetStatus =
        (status == null || status.isBlank()) ? ConversationStatus.ACTIVE.name() : status.trim();
    var pinned = new java.util.HashSet<String>();
    List<ConversationDto> results = new ArrayList<>();
    for (ConversationMemberEntity member : memberships) {
      if (Boolean.TRUE.equals(member.getPinned())) pinned.add(member.getConversationId());
      ConversationEntity conv = conversationMapper.selectById(member.getConversationId());
      if (conv == null) {
        continue;
      }
      if (teamId != null && !teamId.isBlank() && !teamId.equals(conv.getTeamId())) {
        continue;
      }
      if (type != null && !type.isBlank() && !type.equalsIgnoreCase(conv.getType())) {
        continue;
      }
      if (!targetStatus.equalsIgnoreCase(conv.getStatus())) {
        continue;
      }
      long lastReadSeq =
          loadLastReadSeq(conv.getId(), member.getTeamMemberId(), member.getJoinedSeq());
      UnreadCount unread =
          UnreadCalculator.calculateUnread(safeSeq(conv.getLastSeq()), lastReadSeq);
      UnreadCount mentionUnread =
          calculateMentionUnread(conv.getId(), member.getTeamMemberId(), userId, lastReadSeq);
      results.add(toDto(conv, unread, mentionUnread));
    }

    results.sort(
        Comparator.comparing((ConversationDto c) -> !pinned.contains(c.id()))
            .thenComparing(
                ConversationDto::lastMessageAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(ConversationDto::id));
    return results;
  }

  /**
   * 获取会话详情（IM-004）。
   *
   * @param conversationId 会话 ID
   * @param userId 当前用户 ID
   * @return 会话详情 DTO
   */
  public ConversationDto getConversationDetail(String conversationId, String userId) {
    ConversationEntity conv = requireConversation(conversationId);
    ConversationMemberEntity member = requireActiveMemberByUser(conversationId, userId);
    long lastReadSeq =
        loadLastReadSeq(conversationId, member.getTeamMemberId(), member.getJoinedSeq());
    UnreadCount unread = UnreadCalculator.calculateUnread(safeSeq(conv.getLastSeq()), lastReadSeq);
    UnreadCount mentionUnread =
        calculateMentionUnread(conversationId, member.getTeamMemberId(), userId, lastReadSeq);
    return toDto(conv, unread, mentionUnread);
  }

  /**
   * 重命名会话或修改描述（IM-005），校验乐观锁版本并广播 {@code CONV_UPDATED}。
   *
   * @param conversationId 会话 ID
   * @param name 新名称（可选）
   * @param description 新描述（可选）
   * @param expectedVersion 期望版本号（可选）
   * @param operatorUserId 操作人用户 ID
   * @return 更新后的会话 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public ConversationDto updateConversation(
      String conversationId,
      String name,
      String description,
      Integer expectedVersion,
      String operatorUserId) {
    ConversationEntity conv = requireConversation(conversationId);
    requireTeamAdmin(conv.getTeamId(), operatorUserId);
    assertVersionMatches(conv, expectedVersion);

    List<String> changedFields = new ArrayList<>();
    if (name != null && !name.isBlank() && !name.trim().equals(conv.getName())) {
      conv.setName(name.trim());
      changedFields.add("name");
    }
    if (description != null && !Objects.equals(description, conv.getDescription())) {
      conv.setDescription(description);
      changedFields.add("description");
    }
    conversationMapper.updateById(conv);

    if (!changedFields.isEmpty()) {
      broadcastConvUpdated(conversationId, changedFields);
    }
    return toDto(conv, new UnreadCount(0, false), new UnreadCount(0, false));
  }

  /**
   * 切换会话响应模式与 {@code agentsCanRead}（IM-015 / R10）。
   *
   * @param conversationId 会话 ID
   * @param responseMode 目标响应模式（可选）
   * @param agentsCanRead 人工讨论期是否允许后续 Agent 读取（可选）
   * @param expectedVersion 期望版本号（可选）
   * @param operatorUserId 操作人用户 ID
   * @return 更新后的会话 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public ConversationDto updateResponseMode(
      String conversationId,
      String responseMode,
      Boolean agentsCanRead,
      Integer expectedVersion,
      String operatorUserId) {
    ConversationEntity conv = requireConversation(conversationId);
    // 允许会话真人成员或团队管理员切换
    if (!isTeamAdmin(conv.getTeamId(), operatorUserId)) {
      requireActiveMemberByUser(conversationId, operatorUserId);
    }
    assertVersionMatches(conv, expectedVersion);

    List<String> changedFields = new ArrayList<>();
    if (responseMode != null && !responseMode.isBlank()) {
      ResponseMode parsed = ResponseMode.parse(responseMode);
      if (!parsed.name().equals(conv.getResponseMode())) {
        conv.setResponseMode(parsed.name());
        changedFields.add("responseMode");
      }
    }
    if (agentsCanRead != null && !Objects.equals(agentsCanRead, conv.getAgentsCanRead())) {
      conv.setAgentsCanRead(agentsCanRead);
      changedFields.add("agentsCanRead");
    }
    conversationMapper.updateById(conv);

    if (!changedFields.isEmpty()) {
      broadcastConvUpdated(conversationId, changedFields);
    }
    return toDto(conv, new UnreadCount(0, false), new UnreadCount(0, false));
  }

  /**
   * 归档会话（只读），推送 {@code KICK(reason=ARCHIVED)} 与 {@code CONV_UPDATED{fields:["status"]}}（IM-010 /
   * R14）。
   *
   * @param conversationId 会话 ID
   * @param operatorUserId 操作人用户 ID
   * @return 归档后的会话 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public ConversationDto archiveConversation(String conversationId, String operatorUserId) {
    ConversationEntity conv = requireConversation(conversationId);
    requireTeamAdmin(conv.getTeamId(), operatorUserId);
    conv.setArchivedWithTeam(false);
    return doArchiveConversation(conv);
  }

  /**
   * 取消归档会话，推送 {@code CONV_UPDATED{fields:["status"]}}（IM-011 / R14）。
   *
   * @param conversationId 会话 ID
   * @param operatorUserId 操作人用户 ID
   * @return 恢复活跃后的会话 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public ConversationDto unarchiveConversation(String conversationId, String operatorUserId) {
    ConversationEntity conv = requireConversation(conversationId);
    requireTeamAdmin(conv.getTeamId(), operatorUserId);
    conv.setStatus(ConversationStatus.ACTIVE.name());
    conv.setArchivedWithTeam(false);
    conv.setArchivedAt(null);
    conversationMapper.updateById(conv);
    broadcastConvUpdated(conversationId, List.of("status"));
    return toDto(conv, new UnreadCount(0, false), new UnreadCount(0, false));
  }

  /**
   * 查询会话成员列表（含 {@code joinedSeq}，IM-007 / R11）。
   *
   * @param conversationId 会话 ID
   * @param userId 当前用户 ID
   * @return 活跃成员列表
   */
  public List<ConversationMemberDto> listMembers(String conversationId, String userId) {
    requireConversation(conversationId);
    requireActiveMemberByUser(conversationId, userId);
    List<ConversationMemberEntity> members =
        memberMapper.selectList(
            new LambdaQueryWrapper<ConversationMemberEntity>()
                .eq(ConversationMemberEntity::getConversationId, conversationId)
                .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name()));
    return members.stream().map(this::toMemberDto).toList();
  }

  /**
   * 向会话添加团队成员（IM-008 / R14）。
   *
   * <p>若成员此前被移出（{@code REMOVED}），复用原记录恢复为 {@code ACTIVE}；当所属会话为 {@code SINCE_JOIN} 时，将 {@code
   * joined_seq} 与 {@code im_read_cursor.last_read_seq} 一并重置为当前 {@code last_seq}（R14）。
   *
   * @param conversationId 会话 ID
   * @param teamMemberIds 待添加的团队成员 ID 列表
   * @param operatorUserId 操作人用户 ID
   * @return 添加/恢复后的成员 DTO 列表
   */
  @Transactional(rollbackFor = Exception.class)
  public List<ConversationMemberDto> addMembers(
      String conversationId, List<String> teamMemberIds, String operatorUserId) {
    ConversationEntity conv = requireConversation(conversationId);
    requireTeamAdmin(conv.getTeamId(), operatorUserId);
    return addMembers(conv, teamMemberIds);
  }

  @Transactional
  public void ensureTaskAgent(String teamId, String conversationId, String memberId) {
    // Lock the sequence allocator until membership and its read cursor are committed.
    var conversation =
        conversationMapper.selectOne(
            new LambdaQueryWrapper<ConversationEntity>()
                .eq(ConversationEntity::getId, conversationId)
                .eq(ConversationEntity::getTeamId, teamId)
                .eq(ConversationEntity::getType, ConversationType.TASK_THREAD.name())
                .eq(ConversationEntity::getStatus, ConversationStatus.ACTIVE.name())
                .last("FOR UPDATE"));
    if (conversation == null) throw new BizException(TeamsErrorCode.IM_4031);
    var agent =
        orgFacade
            .findMemberById(teamId, memberId)
            .filter(m -> "ACTIVE".equals(m.status()) && "AGENT".equals(m.memberType()))
            .orElseThrow(() -> new BizException(TeamsErrorCode.IM_4031));
    var existing = conversationMember(conversationId, memberId);
    if (existing == null) {
      insertNewConversationMember(
          conversationId, agent, safeSeq(conversation.getLastSeq()), nowShanghai());
    } else if (!ConversationMemberStatus.ACTIVE.name().equals(existing.getStatus())) {
      // Assignment never undoes an explicit removal from the task conversation.
      throw new BizException(TeamsErrorCode.IM_4031, "请先重新授权该 Bot 参与任务会话");
    }
  }

  private ConversationMemberEntity conversationMember(String conversationId, String memberId) {
    return memberMapper.selectOne(
        new LambdaQueryWrapper<ConversationMemberEntity>()
            .eq(ConversationMemberEntity::getConversationId, conversationId)
            .eq(ConversationMemberEntity::getTeamMemberId, memberId));
  }

  public long agentHistoryAfter(String conversationId, String memberId) {
    var conversation = requireConversation(conversationId);
    var member = conversationMember(conversationId, memberId);
    if (member == null
        || !"AGENT".equals(member.getMemberType())
        || !ConversationMemberStatus.ACTIVE.name().equals(member.getStatus()))
      throw new BizException(TeamsErrorCode.IM_4031);
    return ConversationType.TASK_THREAD.name().equals(conversation.getType())
            || HistoryVisibility.SINCE_JOIN.name().equals(conversation.getHistoryVisibility())
        ? safeSeq(member.getJoinedSeq())
        : 0L;
  }

  @Transactional
  public void joinDefaultChannel(String teamId, String teamMemberId) {
    ConversationEntity channel =
        conversationMapper.selectOne(
            new LambdaQueryWrapper<ConversationEntity>()
                .eq(ConversationEntity::getTeamId, teamId)
                .eq(ConversationEntity::getIsDefault, true)
                .eq(ConversationEntity::getStatus, ConversationStatus.ACTIVE.name()));
    if (channel != null) addMembers(channel, List.of(teamMemberId));
  }

  private List<ConversationMemberDto> addMembers(
      ConversationEntity conv, List<String> teamMemberIds) {
    String conversationId = conv.getId();
    if (teamMemberIds == null || teamMemberIds.isEmpty()) {
      return List.of();
    }

    long currentLastSeq = safeSeq(conv.getLastSeq());
    boolean sinceJoin = HistoryVisibility.SINCE_JOIN.name().equals(conv.getHistoryVisibility());
    LocalDateTime now = nowShanghai();
    List<ConversationMemberDto> added = new ArrayList<>();

    for (String teamMemberId : new LinkedHashSet<>(teamMemberIds)) {
      TeamMemberDto teamMember =
          orgFacade
              .findMemberById(conv.getTeamId(), teamMemberId)
              .filter(m -> "ACTIVE".equalsIgnoreCase(m.status()))
              .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4000, "成员不属于该团队或非活跃状态"));

      ConversationMemberEntity existing =
          memberMapper.selectOne(
              new LambdaQueryWrapper<ConversationMemberEntity>()
                  .eq(ConversationMemberEntity::getConversationId, conversationId)
                  .eq(ConversationMemberEntity::getTeamMemberId, teamMemberId)
                  .last("LIMIT 1"));

      if (existing == null) {
        ConversationMemberEntity created =
            insertNewConversationMember(conversationId, teamMember, currentLastSeq, now);
        added.add(toMemberDto(created));
      } else if (ConversationMemberStatus.REMOVED.name().equals(existing.getStatus())) {
        // R14: 成员重入复用原记录；SINCE_JOIN 同步重置 joined_seq 与 last_read_seq
        existing.setStatus(ConversationMemberStatus.ACTIVE.name());
        existing.setRemovedAt(null);
        existing.setJoinedAt(now);
        boolean resetHistory =
            sinceJoin
                || (ConversationType.TASK_THREAD.name().equals(conv.getType())
                    && "AGENT".equals(teamMember.memberType()));
        if (resetHistory) {
          existing.setJoinedSeq(currentLastSeq);
        }
        memberMapper.updateById(existing);
        if (resetHistory) {
          resetReadCursor(conversationId, teamMemberId, currentLastSeq, now);
        }
        added.add(toMemberDto(existing));
      } else {
        added.add(toMemberDto(existing));
      }
    }
    return added;
  }

  /**
   * 从会话移除指定成员并立即推送 {@code KICK(scope=CONVERSATION, reason=REMOVED)}（IM-008 / IM-044）。
   *
   * @param conversationId 会话 ID
   * @param teamMemberId 团队成员 ID
   * @param operatorUserId 操作人用户 ID
   */
  @Transactional(rollbackFor = Exception.class)
  public void removeMember(String conversationId, String teamMemberId, String operatorUserId) {
    ConversationEntity conv = requireConversation(conversationId);
    requireTeamAdmin(conv.getTeamId(), operatorUserId);
    ConversationMemberEntity member =
        memberMapper.selectOne(
            new LambdaQueryWrapper<ConversationMemberEntity>()
                .eq(ConversationMemberEntity::getConversationId, conversationId)
                .eq(ConversationMemberEntity::getTeamMemberId, teamMemberId)
                .last("LIMIT 1"));
    if (member == null || ConversationMemberStatus.REMOVED.name().equals(member.getStatus())) {
      return;
    }
    member.setStatus(ConversationMemberStatus.REMOVED.name());
    member.setRemovedAt(nowShanghai());
    memberMapper.updateById(member);
    WsSessionPushPort pushPort = wsPushPort();
    if (pushPort != null && member.getUserId() != null) {
      pushPort.kickFromConversation(member.getUserId(), conversationId, "REMOVED");
    }
  }

  /**
   * 处理已读上报（HTTP {@code :read} 或 WebSocket {@code READ} 帧，R9）。
   *
   * <p>游标按 {@code LEAST(GREATEST(old, reported), lastSeq)} 更新，并向本人的其他在线端推送 {@code UNREAD}。
   *
   * @param conversationId 会话 ID
   * @param userId 当前用户 ID
   * @param reportedSeq 客户端上报的已读序号
   * @param excludeWsSessionId 触发上报的 WebSocket 会话 ID（HTTP 调用传 {@code null}）
   * @return 钳位后的最终已读序号
   */
  @Transactional(rollbackFor = Exception.class)
  public long markRead(
      String conversationId, String userId, long reportedSeq, String excludeWsSessionId) {
    ConversationEntity conv = requireConversation(conversationId);
    ConversationMemberEntity member = requireActiveMemberByUser(conversationId, userId);
    long lastSeq = safeSeq(conv.getLastSeq());

    ReadCursorEntity cursor =
        readCursorMapper.selectOne(
            new LambdaQueryWrapper<ReadCursorEntity>()
                .eq(ReadCursorEntity::getConversationId, conversationId)
                .eq(ReadCursorEntity::getTeamMemberId, member.getTeamMemberId())
                .last("LIMIT 1"));

    long oldReadSeq =
        cursor == null ? safeSeq(member.getJoinedSeq()) : safeSeq(cursor.getLastReadSeq());
    long newReadSeq = UnreadCalculator.clampReportedReadSeq(oldReadSeq, reportedSeq, lastSeq);
    LocalDateTime now = nowShanghai();

    if (cursor == null) {
      cursor = new ReadCursorEntity();
      cursor.setId(IdGenerator.nextId());
      cursor.setConversationId(conversationId);
      cursor.setTeamMemberId(member.getTeamMemberId());
      cursor.setLastReadSeq(newReadSeq);
      cursor.setLastReadAt(now);
      readCursorMapper.insert(cursor);
    } else if (newReadSeq != oldReadSeq) {
      cursor.setLastReadSeq(newReadSeq);
      cursor.setLastReadAt(now);
      readCursorMapper.updateById(cursor);
    }

    WsSessionPushPort pushPort = wsPushPort();
    if (pushPort != null) {
      UnreadCount unread = UnreadCalculator.calculateUnread(lastSeq, newReadSeq);
      UnreadCount mentionUnread =
          calculateMentionUnread(conversationId, member.getTeamMemberId(), userId, newReadSeq);
      Map<String, Object> unreadFrame = new LinkedHashMap<>();
      unreadFrame.put("conversationId", conversationId);
      unreadFrame.put("unreadCount", unread.count());
      unreadFrame.put("unreadOverflow", unread.overflow());
      unreadFrame.put("mentionUnreadCount", mentionUnread.count());
      unreadFrame.put("mentionUnreadOverflow", mentionUnread.overflow());
      pushPort.sendToUser(userId, excludeWsSessionId, "UNREAD", conversationId, unreadFrame);
    }
    return newReadSeq;
  }

  /**
   * 汇总当前用户在全部活跃会话中的未读总数与 @我 未读总数（99 上限规则，IM-032）。
   *
   * @param userId 当前用户 ID
   * @return 全局未读汇总
   */
  public UnreadSummaryDto getUnreadSummary(String userId) {
    List<ConversationMemberEntity> memberships =
        memberMapper.selectList(
            new LambdaQueryWrapper<ConversationMemberEntity>()
                .eq(ConversationMemberEntity::getUserId, userId)
                .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name()));
    long totalRaw = 0L;
    long mentionRaw = 0L;
    for (ConversationMemberEntity member : memberships) {
      ConversationEntity conv = conversationMapper.selectById(member.getConversationId());
      if (conv == null || !ConversationStatus.ACTIVE.name().equals(conv.getStatus())) {
        continue;
      }
      long lastReadSeq =
          loadLastReadSeq(conv.getId(), member.getTeamMemberId(), member.getJoinedSeq());
      totalRaw += Math.max(0L, safeSeq(conv.getLastSeq()) - lastReadSeq);
      mentionRaw +=
          countRawMentionUnread(conv.getId(), member.getTeamMemberId(), userId, lastReadSeq);
    }
    UnreadCount total = UnreadCalculator.capCount(totalRaw);
    UnreadCount mention = UnreadCalculator.capCount(mentionRaw);
    return new UnreadSummaryDto(
        total.count(), total.overflow(), mention.count(), mention.overflow());
  }

  /**
   * 团队归档联动：将团队下全部活跃会话归档并广播 {@code CONV_UPDATED} 与 {@code KICK}（R14）。
   *
   * @param teamId 团队 ID
   */
  @Transactional(rollbackFor = Exception.class)
  public void archiveTeamConversations(String teamId) {
    List<ConversationEntity> activeConvs =
        conversationMapper.selectList(
            new LambdaQueryWrapper<ConversationEntity>()
                .eq(ConversationEntity::getTeamId, teamId)
                .eq(ConversationEntity::getStatus, ConversationStatus.ACTIVE.name()));
    for (ConversationEntity conv : activeConvs) {
      conv.setArchivedWithTeam(true);
      doArchiveConversation(conv);
    }
  }

  /**
   * 团队成员移除联动：将该成员从团队下全部会话移出并推送 {@code KICK}（IM-008 / IM-044）。
   *
   * @param teamId 团队 ID
   * @param teamMemberId 被移除的团队成员 ID
   * @param userId 真人用户 ID（Agent 可为 {@code null}）
   */
  @Transactional(rollbackFor = Exception.class)
  public void removeMemberFromTeamConversations(String teamId, String teamMemberId, String userId) {
    List<ConversationEntity> teamConvs =
        conversationMapper.selectList(
            new LambdaQueryWrapper<ConversationEntity>().eq(ConversationEntity::getTeamId, teamId));
    LocalDateTime now = nowShanghai();
    for (ConversationEntity conv : teamConvs) {
      ConversationMemberEntity member =
          memberMapper.selectOne(
              new LambdaQueryWrapper<ConversationMemberEntity>()
                  .eq(ConversationMemberEntity::getConversationId, conv.getId())
                  .eq(ConversationMemberEntity::getTeamMemberId, teamMemberId)
                  .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name())
                  .last("LIMIT 1"));
      if (member != null) {
        member.setStatus(ConversationMemberStatus.REMOVED.name());
        member.setRemovedAt(now);
        memberMapper.updateById(member);
        WsSessionPushPort pushPort = wsPushPort();
        if (pushPort != null && userId != null && !userId.isBlank()) {
          pushPort.kickFromConversation(userId, conv.getId(), "REMOVED");
        }
      }
    }
  }

  /**
   * 查询并校验会话存在，不存在抛出 {@code COMMON_4040}。
   *
   * @param conversationId 会话 ID
   * @return 会话实体
   */
  public ConversationEntity requireConversation(String conversationId) {
    ConversationEntity entity = conversationMapper.selectById(conversationId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "会话不存在");
    }
    return entity;
  }

  /**
   * 校验用户是否为指定会话的活跃成员，不是则抛出 {@code IM_4031}。
   *
   * @param conversationId 会话 ID
   * @param userId 用户 ID
   * @return 活跃会话成员实体
   */
  public ConversationMemberEntity requireActiveMemberByUser(String conversationId, String userId) {
    ConversationMemberEntity member =
        memberMapper.selectOne(
            new LambdaQueryWrapper<ConversationMemberEntity>()
                .eq(ConversationMemberEntity::getConversationId, conversationId)
                .eq(ConversationMemberEntity::getUserId, userId)
                .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name())
                .last("LIMIT 1"));
    if (member == null) {
      throw new BizException(TeamsErrorCode.IM_4031);
    }
    return member;
  }

  /**
   * 判断用户是否为指定团队的管理员（{@code OWNER} / {@code ADMIN}）。
   *
   * @param teamId 团队 ID
   * @param userId 用户 ID
   * @return 是管理员返回 {@code true}
   */
  public boolean isTeamAdmin(String teamId, String userId) {
    if (userId == null || userId.isBlank()) {
      return false;
    }
    Optional<TeamMemberDto> member = orgFacade.findHumanMember(teamId, userId);
    return member.isPresent()
        && "ACTIVE".equalsIgnoreCase(member.get().status())
        && ADMIN_TEAM_ROLES.contains(member.get().teamRole());
  }

  /**
   * 强制断开指定用户的全部 WebSocket 连接并发送 {@code KICK(scope=CONNECTION)}（IM-044）。
   *
   * @param userId 用户 ID
   * @param reason 踢出原因
   */
  public void kickUserConnections(String userId, String reason) {
    WsSessionPushPort pushPort = wsPushPort();
    if (pushPort != null && userId != null && !userId.isBlank()) {
      pushPort.kickUserConnections(userId, reason);
    }
  }

  private ConversationDto doArchiveConversation(ConversationEntity conv) {
    conv.setStatus(ConversationStatus.ARCHIVED.name());
    conv.setArchivedAt(nowShanghai());
    conversationMapper.updateById(conv);
    WsSessionPushPort pushPort = wsPushPort();
    if (pushPort != null) {
      pushPort.kickFromConversation(null, conv.getId(), "ARCHIVED");
      broadcastConvUpdated(conv.getId(), List.of("status"));
    }
    return toDto(conv, new UnreadCount(0, false), new UnreadCount(0, false));
  }

  private void broadcastConvUpdated(String conversationId, List<String> fields) {
    WsSessionPushPort pushPort = wsPushPort();
    if (pushPort == null) {
      return;
    }
    pushPort.broadcastToConversation(
        conversationId,
        "CONV_UPDATED",
        Map.of("conversationId", conversationId, "fields", List.copyOf(fields)));
  }

  private void requireTeamAdmin(String teamId, String userId) {
    if (!isTeamAdmin(teamId, userId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "需要团队管理员权限");
    }
  }

  private static void assertVersionMatches(ConversationEntity conv, Integer expectedVersion) {
    if (expectedVersion != null && !Objects.equals(expectedVersion, conv.getVersion())) {
      throw new BizException(
          CommonErrorCode.COMMON_4090,
          "会话版本冲突",
          Map.of("currentVersion", conv.getVersion() == null ? 0 : conv.getVersion()));
    }
  }

  private List<TeamMemberDto> resolveInitialMembers(String teamId, List<String> requestedIds) {
    List<TeamMemberDto> allActive = orgFacade.listActiveMembers(teamId);
    if (requestedIds == null || requestedIds.isEmpty()) {
      return allActive;
    }
    Set<String> idSet = new LinkedHashSet<>(requestedIds);
    List<TeamMemberDto> selected = allActive.stream().filter(m -> idSet.contains(m.id())).toList();
    if (selected.size() != idSet.size()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "部分初始成员不属于该团队或非活跃状态");
    }
    return selected;
  }

  private ConversationMemberEntity insertNewConversationMember(
      String conversationId, TeamMemberDto teamMember, long joinedSeq, LocalDateTime now) {
    ConversationMemberEntity entity = new ConversationMemberEntity();
    entity.setId(IdGenerator.nextId());
    entity.setConversationId(conversationId);
    entity.setTeamMemberId(teamMember.id());
    entity.setMemberType(teamMember.memberType());
    entity.setUserId(teamMember.userId());
    entity.setStatus(ConversationMemberStatus.ACTIVE.name());
    entity.setJoinedAt(now);
    entity.setJoinedSeq(joinedSeq);
    entity.setPinned(false);
    entity.setMuted(false);
    memberMapper.insert(entity);

    ReadCursorEntity cursor = new ReadCursorEntity();
    cursor.setId(IdGenerator.nextId());
    cursor.setConversationId(conversationId);
    cursor.setTeamMemberId(teamMember.id());
    cursor.setLastReadSeq(joinedSeq);
    cursor.setLastReadAt(now);
    readCursorMapper.insert(cursor);
    return entity;
  }

  private void resetReadCursor(
      String conversationId, String teamMemberId, long seq, LocalDateTime now) {
    ReadCursorEntity existing =
        readCursorMapper.selectOne(
            new LambdaQueryWrapper<ReadCursorEntity>()
                .eq(ReadCursorEntity::getConversationId, conversationId)
                .eq(ReadCursorEntity::getTeamMemberId, teamMemberId)
                .last("LIMIT 1"));
    if (existing == null) {
      ReadCursorEntity cursor = new ReadCursorEntity();
      cursor.setId(IdGenerator.nextId());
      cursor.setConversationId(conversationId);
      cursor.setTeamMemberId(teamMemberId);
      cursor.setLastReadSeq(seq);
      cursor.setLastReadAt(now);
      readCursorMapper.insert(cursor);
    } else {
      existing.setLastReadSeq(seq);
      existing.setLastReadAt(now);
      readCursorMapper.updateById(existing);
    }
  }

  private long loadLastReadSeq(String conversationId, String teamMemberId, Long joinedSeq) {
    ReadCursorEntity cursor =
        readCursorMapper.selectOne(
            new LambdaQueryWrapper<ReadCursorEntity>()
                .eq(ReadCursorEntity::getConversationId, conversationId)
                .eq(ReadCursorEntity::getTeamMemberId, teamMemberId)
                .last("LIMIT 1"));
    if (cursor == null || cursor.getLastReadSeq() == null) {
      return safeSeq(joinedSeq);
    }
    return cursor.getLastReadSeq();
  }

  private UnreadCount calculateMentionUnread(
      String conversationId, String teamMemberId, String userId, long lastReadSeq) {
    long count = countRawMentionUnread(conversationId, teamMemberId, userId, lastReadSeq);
    return UnreadCalculator.capCount(count);
  }

  private long countRawMentionUnread(
      String conversationId, String teamMemberId, String userId, long lastReadSeq) {
    Long count =
        mentionMapper.selectCount(
            new LambdaQueryWrapper<MessageMentionEntity>()
                .eq(MessageMentionEntity::getConversationId, conversationId)
                .gt(MessageMentionEntity::getSeq, lastReadSeq)
                .and(
                    w ->
                        w.eq(MessageMentionEntity::getTargetMemberId, teamMemberId)
                            .or()
                            .eq(MessageMentionEntity::getTargetUserId, userId)
                            .or()
                            .eq(MessageMentionEntity::getTargetType, "ALL_HUMANS")));
    return count == null ? 0L : count;
  }

  private ConversationDto toDto(
      ConversationEntity entity, UnreadCount unread, UnreadCount mentionUnread) {
    return new ConversationDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getTeamSessionId(),
        entity.getType(),
        entity.getName(),
        entity.getDescription(),
        Boolean.TRUE.equals(entity.getIsDefault()),
        entity.getStatus(),
        entity.getResponseMode(),
        Boolean.TRUE.equals(entity.getAgentsCanRead()),
        entity.getHistoryVisibility(),
        safeSeq(entity.getLastSeq()),
        entity.getLastMessageId(),
        entity.getLastMessageAt(),
        entity.getLastMessagePreview(),
        entity.getArchivedAt(),
        entity.getVersion(),
        unread.count(),
        unread.overflow(),
        mentionUnread.count(),
        mentionUnread.overflow());
  }

  private ConversationMemberDto toMemberDto(ConversationMemberEntity entity) {
    boolean isAgent = "AGENT".equalsIgnoreCase(entity.getMemberType());
    return new ConversationMemberDto(
        entity.getId(),
        entity.getConversationId(),
        entity.getTeamMemberId(),
        entity.getMemberType(),
        entity.getUserId(),
        entity.getStatus(),
        entity.getJoinedAt(),
        safeSeq(entity.getJoinedSeq()),
        entity.getRemovedAt(),
        Boolean.TRUE.equals(entity.getPinned()),
        Boolean.TRUE.equals(entity.getMuted()),
        isAgent ? null : "OFFLINE",
        isAgent ? "IDLE" : null);
  }

  private static long safeSeq(Long seq) {
    return seq == null ? 0L : seq;
  }

  private static LocalDateTime nowShanghai() {
    return LocalDateTime.now(SHANGHAI_ZONE);
  }

  public java.util.Optional<com.cimi.teams.im.api.ImFacade.ConversationRef> visibleConversation(
      String id, String user) {
    if (!memberMapper.exists(
        new LambdaQueryWrapper<ConversationMemberEntity>()
            .eq(ConversationMemberEntity::getConversationId, id)
            .eq(ConversationMemberEntity::getUserId, user)
            .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name())))
      return java.util.Optional.empty();
    return java.util.Optional.ofNullable(conversationMapper.selectById(id))
        .map(c -> new com.cimi.teams.im.api.ImFacade.ConversationRef(c.getTeamId(), c.getName()));
  }

  public long delivered(String conversation, String user) {
    var member = requireActiveMemberByUser(conversation, user);
    return readCursorMapper.delivered(conversation, member.getTeamMemberId());
  }

  public void acknowledgeDelivery(String conversation, String user, long seq) {
    var member = requireActiveMemberByUser(conversation, user);
    var latest = requireConversation(conversation).getLastSeq();
    if (seq < 1 || latest == null || seq > latest)
      throw new BizException(CommonErrorCode.COMMON_4000, "送达序号越界");
    readCursorMapper.deliver(
        IdGenerator.nextId(), conversation, member.getTeamMemberId(), seq, user);
  }

  @org.springframework.context.event.EventListener
  public void onRestored(com.cimi.teams.org.api.TeamRestored restored) {
    conversationMapper.update(
        null,
        new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<ConversationEntity>()
            .eq("team_id", restored.teamId())
            .eq("archived_with_team", true)
            .eq("status", "ARCHIVED")
            .set("status", "ACTIVE")
            .set("archived_at", null)
            .set("archived_with_team", false)
            .setSql("version=version+1"));
  }
}
