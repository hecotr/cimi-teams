package com.cimi.teams.iam.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.iam.api.SsoUserSyncCommand;
import com.cimi.teams.iam.api.UserDetailDto;
import com.cimi.teams.iam.api.UserDisabledEvent;
import com.cimi.teams.iam.api.UserSummaryDto;
import com.cimi.teams.iam.api.WsTicketIssueResult;
import com.cimi.teams.iam.domain.BuiltinRole;
import com.cimi.teams.iam.domain.UserAccount;
import com.cimi.teams.iam.domain.UserStatus;
import com.cimi.teams.iam.domain.WsTicket;
import com.cimi.teams.iam.infrastructure.IamRefreshTokenEntity;
import com.cimi.teams.iam.infrastructure.IamRefreshTokenMapper;
import com.cimi.teams.iam.infrastructure.IamRolePermissionEntity;
import com.cimi.teams.iam.infrastructure.IamRolePermissionMapper;
import com.cimi.teams.iam.infrastructure.IamUserEntity;
import com.cimi.teams.iam.infrastructure.IamUserMapper;
import com.cimi.teams.iam.infrastructure.IamUserRoleEntity;
import com.cimi.teams.iam.infrastructure.IamUserRoleMapper;
import com.cimi.teams.iam.infrastructure.WsTicketStore;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IAM 应用服务，实现 {@link IamFacade} 与全部一期账号/认证/WS 票据核心用例。
 *
 * <p>负责协调领域模型 {@link UserAccount} / {@link WsTicket}、MyBatis-Plus 持久化、Redis 一次性票据存储以及用户停用领域事件发布。
 */
@Service
public class IamApplicationService implements IamFacade {

  private static final Logger LOG = LoggerFactory.getLogger(IamApplicationService.class);

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final ZoneOffset BEIJING_OFFSET = ZoneOffset.of("+08:00");
  private static final String SYSTEM_ACTOR = "system";
  private static final String SSO_DISABLE_REASON = "企业 IAM 同步为离职/停用状态";

  private static final int DEFAULT_SEARCH_LIMIT = 20;
  private static final int MAX_SEARCH_LIMIT = 100;

  private static final String COL_SSO_SUBJECT = "sso_subject";
  private static final String COL_STATUS = "status";
  private static final String COL_DISPLAY_NAME = "display_name";
  private static final String COL_USERNAME = "username";
  private static final String COL_DEPARTMENT = "department";
  private static final String COL_CREATE_TIME = "create_time";
  private static final String COL_ID = "id";
  private static final String COL_USER_ID = "user_id";
  private static final String COL_ROLE_CODE = "role_code";
  private static final String COL_REVOKED_AT = "revoked_at";

  private final IamUserMapper userMapper;
  private final IamUserRoleMapper userRoleMapper;
  private final IamRolePermissionMapper rolePermissionMapper;
  private final IamRefreshTokenMapper refreshTokenMapper;
  private final WsTicketStore wsTicketStore;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;
  private final String wsEndpointUrl;

  /**
   * Spring 容器自动装配构造器。
   *
   * @param userMapper 用户 Mapper
   * @param userRoleMapper 用户角色关联 Mapper
   * @param rolePermissionMapper 角色权限点 Mapper
   * @param refreshTokenMapper 刷新令牌 Mapper
   * @param wsTicketStore WebSocket 票据存储
   * @param eventPublisher Spring 领域事件发布器
   * @param wsEndpointUrl WebSocket 接入地址配置
   */
  @Autowired
  public IamApplicationService(
      IamUserMapper userMapper,
      IamUserRoleMapper userRoleMapper,
      IamRolePermissionMapper rolePermissionMapper,
      IamRefreshTokenMapper refreshTokenMapper,
      WsTicketStore wsTicketStore,
      ApplicationEventPublisher eventPublisher,
      @Value("${teams.ws.url:wss://localhost:8080/ws}") String wsEndpointUrl) {
    this(
        userMapper,
        userRoleMapper,
        rolePermissionMapper,
        refreshTokenMapper,
        wsTicketStore,
        eventPublisher,
        Clock.system(BEIJING_ZONE),
        wsEndpointUrl);
  }

  /**
   * 可注入时间源的构造器（供单元测试使用）。
   *
   * @param userMapper 用户 Mapper
   * @param userRoleMapper 用户角色关联 Mapper
   * @param rolePermissionMapper 角色权限点 Mapper
   * @param refreshTokenMapper 刷新令牌 Mapper
   * @param wsTicketStore WebSocket 票据存储
   * @param eventPublisher 领域事件发布器
   * @param clock 时钟源
   * @param wsEndpointUrl WebSocket 接入地址
   */
  public IamApplicationService(
      IamUserMapper userMapper,
      IamUserRoleMapper userRoleMapper,
      IamRolePermissionMapper rolePermissionMapper,
      IamRefreshTokenMapper refreshTokenMapper,
      WsTicketStore wsTicketStore,
      ApplicationEventPublisher eventPublisher,
      Clock clock,
      String wsEndpointUrl) {
    this.userMapper = Objects.requireNonNull(userMapper, "userMapper must not be null");
    this.userRoleMapper = Objects.requireNonNull(userRoleMapper, "userRoleMapper must not be null");
    this.rolePermissionMapper =
        Objects.requireNonNull(rolePermissionMapper, "rolePermissionMapper must not be null");
    this.refreshTokenMapper =
        Objects.requireNonNull(refreshTokenMapper, "refreshTokenMapper must not be null");
    this.wsTicketStore = Objects.requireNonNull(wsTicketStore, "wsTicketStore must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
    this.wsEndpointUrl =
        (wsEndpointUrl == null || wsEndpointUrl.isBlank())
            ? "wss://localhost:8080/ws"
            : wsEndpointUrl.trim();
  }

  @Override
  public Optional<UserSummaryDto> findUserById(String userId) {
    if (userId == null || userId.isBlank()) {
      return Optional.empty();
    }
    IamUserEntity entity = userMapper.selectById(userId.trim());
    return Optional.ofNullable(entity).map(IamApplicationService::toSummaryDto);
  }

  @Override
  public Map<String, UserSummaryDto> findUsersByIds(Collection<String> userIds) {
    if (userIds == null || userIds.isEmpty()) {
      return Map.of();
    }
    Set<String> distinctIds = new LinkedHashSet<>();
    for (String id : userIds) {
      if (id != null && !id.isBlank()) {
        distinctIds.add(id.trim());
      }
    }
    if (distinctIds.isEmpty()) {
      return Map.of();
    }
    List<IamUserEntity> entities = userMapper.selectByIds(distinctIds);
    if (entities == null || entities.isEmpty()) {
      return Map.of();
    }
    Map<String, UserSummaryDto> result = new LinkedHashMap<>();
    for (IamUserEntity entity : entities) {
      result.put(entity.getId(), toSummaryDto(entity));
    }
    return Collections.unmodifiableMap(result);
  }

  @Override
  public UserSummaryDto requireActiveUser(String userId) {
    IamUserEntity entity = loadUserEntityOrThrow(userId);
    UserAccount account = toDomain(entity);
    account.requireActive();
    return toSummaryDto(entity);
  }

  /**
   * 查询当前登录用户的个人资料、平台角色与权限点（ACC-004）。
   *
   * @param userId 当前登录用户 ID
   * @return 包含角色与权限点的用户详情
   */
  public UserDetailDto getCurrentUserProfile(String userId) {
    IamUserEntity entity = loadUserEntityOrThrow(userId);
    UserAccount account = toDomain(entity);
    account.requireActive();
    return buildUserDetail(entity);
  }

  /**
   * 查询指定用户详情（ACC-006）。
   *
   * @param userId 目标用户 ID
   * @return 用户详情
   */
  public UserDetailDto getUserDetail(String userId) {
    IamUserEntity entity = loadUserEntityOrThrow(userId);
    return buildUserDetail(entity);
  }

  /**
   * 按关键字（姓名/工号）与部门检索活跃用户（ACC-006）。
   *
   * @param keyword 姓名或工号关键字（可选）
   * @param department 部门名称筛选（可选）
   * @param limit 返回条数上限，缺省或非法时使用 20，最大不超过 100
   * @return 匹配的活跃用户摘要列表
   */
  public List<UserSummaryDto> searchUsers(String keyword, String department, int limit) {
    int effectiveLimit = normalizeLimit(limit);
    QueryWrapper<IamUserEntity> query = new QueryWrapper<>();
    query.eq(COL_STATUS, UserStatus.ACTIVE.name());

    if (keyword != null && !keyword.isBlank()) {
      String trimmedKeyword = keyword.trim();
      query.and(
          wrapper ->
              wrapper
                  .like(COL_DISPLAY_NAME, trimmedKeyword)
                  .or()
                  .like(COL_USERNAME, trimmedKeyword));
    }
    if (department != null && !department.isBlank()) {
      query.eq(COL_DEPARTMENT, department.trim());
    }
    query.orderByDesc(COL_CREATE_TIME, COL_ID);
    query.last("LIMIT " + effectiveLimit);

    List<IamUserEntity> entities = userMapper.selectList(query);
    if (entities == null || entities.isEmpty()) {
      return List.of();
    }
    return entities.stream().map(IamApplicationService::toSummaryDto).toList();
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public UserSummaryDto syncUserFromSso(SsoUserSyncCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "SSO 同步请求不能为空");
    }
    if (command.ssoSubject() == null || command.ssoSubject().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "SSO 主体标识不能为空");
    }
    LocalDateTime now = nowBeijing();

    QueryWrapper<IamUserEntity> query = new QueryWrapper<>();
    query.eq(COL_SSO_SUBJECT, command.ssoSubject().trim());
    IamUserEntity existing = userMapper.selectOne(query);

    if (existing == null) {
      UserAccount created =
          UserAccount.createFromSso(
              IdGenerator.nextId(),
              command.ssoSubject(),
              command.username(),
              command.displayName(),
              command.email(),
              command.mobile(),
              command.avatarUrl(),
              command.department(),
              now);
      if (!command.active()) {
        created.disable(now);
      }
      IamUserEntity newEntity = toEntity(created);
      userMapper.insert(newEntity);
      LOG.info(
          "SSO first-time user provisioned: userId={}, username={}, status={}",
          newEntity.getId(),
          newEntity.getUsername(),
          newEntity.getStatus());
      return toSummaryDto(newEntity);
    }

    UserAccount account = toDomain(existing);
    account.syncProfile(
        command.displayName(),
        command.email(),
        command.mobile(),
        command.avatarUrl(),
        command.department(),
        now);

    boolean disabledNow = false;
    if (!command.active()) {
      disabledNow = account.disable(now);
    }

    applyDomainToEntity(account, existing);
    userMapper.updateById(existing);

    if (disabledNow) {
      revokeUserRefreshTokens(existing.getId(), now);
      publishUserDisabledEvent(existing, SSO_DISABLE_REASON);
    }
    return toSummaryDto(existing);
  }

  /**
   * 为活跃用户签发一次性 WebSocket 连接票据（ACC-008，30 秒 TTL）。
   *
   * @param userId 用户 ID
   * @return 票据签发结果
   */
  public WsTicketIssueResult issueWsTicket(String userId) {
    UserSummaryDto user = requireActiveUser(userId);
    Instant now = clock.instant();
    String token = IdGenerator.nextId() + IdGenerator.nextId();
    WsTicket ticket = WsTicket.issue(token, user.id(), now, WsTicket.DEFAULT_TTL);
    wsTicketStore.save(ticket, WsTicket.DEFAULT_TTL);
    return new WsTicketIssueResult(ticket.getTicket(), WsTicket.DEFAULT_TTL_SECONDS, wsEndpointUrl);
  }

  @Override
  public String verifyAndConsumeWsTicket(String ticket) {
    if (ticket == null || ticket.isBlank()) {
      throw new BizException(TeamsErrorCode.WS_4011, "WebSocket 票据不能为空");
    }
    String userId =
        wsTicketStore
            .consumeAtomically(ticket.trim())
            .orElseThrow(() -> new BizException(TeamsErrorCode.WS_4011, "WebSocket 票据无效、已过期或已使用"));
    requireActiveUser(userId);
    return userId;
  }

  /**
   * 停用指定用户并触发停用联动（ACC-009）：吊销全部刷新令牌并发布 {@link UserDisabledEvent}。
   *
   * <p>本操作幂等：若目标用户已处于 {@code DISABLED} 状态，则直接返回而不重复发布领域事件。
   *
   * @param userId 目标用户 ID
   * @param reason 停用原因（可选）
   * @return 停用后的用户摘要
   */
  @Transactional(rollbackFor = Exception.class)
  public UserSummaryDto disableUser(String userId, String reason) {
    IamUserEntity entity = loadUserEntityOrThrow(userId);
    UserAccount account = toDomain(entity);
    LocalDateTime now = nowBeijing();

    if (!account.disable(now)) {
      return toSummaryDto(entity);
    }

    applyDomainToEntity(account, entity);
    userMapper.updateById(entity);
    revokeUserRefreshTokens(entity.getId(), now);
    publishUserDisabledEvent(entity, reason);
    return toSummaryDto(entity);
  }

  private IamUserEntity loadUserEntityOrThrow(String userId) {
    if (userId == null || userId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "用户 ID 不能为空");
    }
    IamUserEntity entity = userMapper.selectById(userId.trim());
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "用户不存在: " + userId);
    }
    return entity;
  }

  private UserDetailDto buildUserDetail(IamUserEntity entity) {
    List<String> roles = loadUserRoles(entity.getId());
    List<String> permissions = loadPermissionsByRoles(roles);
    return new UserDetailDto(
        entity.getId(),
        entity.getUsername(),
        entity.getDisplayName(),
        entity.getEmail(),
        entity.getMobile(),
        entity.getAvatarUrl(),
        entity.getDepartment(),
        entity.getStatus(),
        roles,
        permissions,
        toBeijingOffset(entity.getLastLoginAt()),
        toBeijingOffset(entity.getDisabledAt()));
  }

  private List<String> loadUserRoles(String userId) {
    QueryWrapper<IamUserRoleEntity> query = new QueryWrapper<>();
    query.eq(COL_USER_ID, userId);
    List<IamUserRoleEntity> assignments = userRoleMapper.selectList(query);
    if (assignments == null || assignments.isEmpty()) {
      return List.of(BuiltinRole.USER);
    }
    Set<String> roles = new LinkedHashSet<>();
    for (IamUserRoleEntity assignment : assignments) {
      if (assignment.getRoleCode() != null && !assignment.getRoleCode().isBlank()) {
        roles.add(assignment.getRoleCode().trim());
      }
    }
    return roles.isEmpty() ? List.of(BuiltinRole.USER) : List.copyOf(roles);
  }

  private List<String> loadPermissionsByRoles(List<String> roles) {
    if (roles == null || roles.isEmpty()) {
      return List.of();
    }
    QueryWrapper<IamRolePermissionEntity> query = new QueryWrapper<>();
    query.in(COL_ROLE_CODE, roles);
    List<IamRolePermissionEntity> entities = rolePermissionMapper.selectList(query);
    if (entities == null || entities.isEmpty()) {
      return List.of();
    }
    Set<String> permissions = new TreeSet<>();
    for (IamRolePermissionEntity entity : entities) {
      if (entity.getPermission() != null && !entity.getPermission().isBlank()) {
        permissions.add(entity.getPermission().trim());
      }
    }
    return List.copyOf(permissions);
  }

  private void revokeUserRefreshTokens(String userId, LocalDateTime now) {
    UpdateWrapper<IamRefreshTokenEntity> update = new UpdateWrapper<>();
    update.eq(COL_USER_ID, userId).isNull(COL_REVOKED_AT).set(COL_REVOKED_AT, now);
    refreshTokenMapper.update(null, update);
  }

  private void publishUserDisabledEvent(IamUserEntity entity, String reason) {
    String operator =
        RequestContextHolder.get().map(ctx -> ctx.actorIdentity()).orElse(SYSTEM_ACTOR);
    UserDisabledEvent event =
        UserDisabledEvent.of(
            entity.getId(), entity.getUsername(), reason, operator, clock.instant());
    eventPublisher.publishEvent(event);
    LOG.info(
        "Published UserDisabledEvent: eventId={}, userId={}, disabledBy={}",
        event.eventId(),
        event.userId(),
        event.disabledBy());
  }

  private LocalDateTime nowBeijing() {
    return LocalDateTime.now(clock.withZone(BEIJING_ZONE));
  }

  private static OffsetDateTime toBeijingOffset(LocalDateTime dateTime) {
    return dateTime == null ? null : dateTime.atOffset(BEIJING_OFFSET);
  }

  private static int normalizeLimit(int limit) {
    if (limit <= 0) {
      return DEFAULT_SEARCH_LIMIT;
    }
    return Math.min(limit, MAX_SEARCH_LIMIT);
  }

  private static UserAccount toDomain(IamUserEntity entity) {
    return new UserAccount(
        entity.getId(),
        entity.getSsoSubject(),
        entity.getUsername(),
        entity.getDisplayName(),
        entity.getEmail(),
        entity.getMobile(),
        entity.getAvatarUrl(),
        entity.getDepartment(),
        UserStatus.fromCode(entity.getStatus()),
        entity.getDisabledAt(),
        entity.getLastLoginAt(),
        entity.getSyncedAt(),
        entity.getVersion());
  }

  private static IamUserEntity toEntity(UserAccount account) {
    IamUserEntity entity = new IamUserEntity();
    entity.setId(account.getId());
    entity.setSsoSubject(account.getSsoSubject());
    entity.setUsername(account.getUsername());
    applyDomainToEntity(account, entity);
    entity.setVersion(account.getVersion());
    return entity;
  }

  private static void applyDomainToEntity(UserAccount account, IamUserEntity entity) {
    entity.setDisplayName(account.getDisplayName());
    entity.setEmail(account.getEmail());
    entity.setMobile(account.getMobile());
    entity.setAvatarUrl(account.getAvatarUrl());
    entity.setDepartment(account.getDepartment());
    entity.setStatus(account.getStatus().name());
    entity.setDisabledAt(account.getDisabledAt());
    entity.setLastLoginAt(account.getLastLoginAt());
    entity.setSyncedAt(account.getSyncedAt());
  }

  private static UserSummaryDto toSummaryDto(IamUserEntity entity) {
    return new UserSummaryDto(
        entity.getId(),
        entity.getUsername(),
        entity.getDisplayName(),
        entity.getEmail(),
        entity.getMobile(),
        entity.getAvatarUrl(),
        entity.getDepartment(),
        entity.getStatus());
  }
}
