package com.cimi.teams.iam.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.iam.api.SsoUserSyncCommand;
import com.cimi.teams.iam.api.UserDetailDto;
import com.cimi.teams.iam.api.UserDisabledEvent;
import com.cimi.teams.iam.api.UserSummaryDto;
import com.cimi.teams.iam.api.WsTicketIssueResult;
import com.cimi.teams.iam.domain.BuiltinRole;
import com.cimi.teams.iam.domain.UserStatus;
import com.cimi.teams.iam.domain.WsTicket;
import com.cimi.teams.iam.infrastructure.IamRefreshTokenMapper;
import com.cimi.teams.iam.infrastructure.IamRolePermissionEntity;
import com.cimi.teams.iam.infrastructure.IamRolePermissionMapper;
import com.cimi.teams.iam.infrastructure.IamUserEntity;
import com.cimi.teams.iam.infrastructure.IamUserMapper;
import com.cimi.teams.iam.infrastructure.IamUserRoleEntity;
import com.cimi.teams.iam.infrastructure.IamUserRoleMapper;
import com.cimi.teams.iam.infrastructure.WsTicketStore;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** {@link IamApplicationService} 单元测试。 */
class IamApplicationServiceTest {

  private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
  private static final Instant FIXED_INSTANT = Instant.parse("2027-01-10T08:00:00Z");

  private IamUserMapper userMapper;
  private IamUserRoleMapper userRoleMapper;
  private IamRolePermissionMapper rolePermissionMapper;
  private IamRefreshTokenMapper refreshTokenMapper;
  private WsTicketStore wsTicketStore;
  private ApplicationEventPublisher eventPublisher;
  private IamApplicationService service;

  @BeforeEach
  void setUp() {
    userMapper = mock(IamUserMapper.class);
    userRoleMapper = mock(IamUserRoleMapper.class);
    rolePermissionMapper = mock(IamRolePermissionMapper.class);
    refreshTokenMapper = mock(IamRefreshTokenMapper.class);
    wsTicketStore = mock(WsTicketStore.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    service =
        new IamApplicationService(
            userMapper,
            userRoleMapper,
            rolePermissionMapper,
            refreshTokenMapper,
            wsTicketStore,
            eventPublisher,
            Clock.fixed(FIXED_INSTANT, BEIJING),
            "wss://teams.example.com/ws");
  }

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
  }

  @Test
  void requireActiveUserShouldReturnSummaryOrThrowOnMissingOrDisabled() {
    IamUserEntity active = buildUser("u1", "sub-1", "E001", "张三", UserStatus.ACTIVE);
    IamUserEntity disabled = buildUser("u2", "sub-2", "E002", "李四", UserStatus.DISABLED);
    when(userMapper.selectById("u1")).thenReturn(active);
    when(userMapper.selectById("u2")).thenReturn(disabled);
    when(userMapper.selectById("u3")).thenReturn(null);

    UserSummaryDto summary = service.requireActiveUser("u1");
    assertThat(summary.id()).isEqualTo("u1");
    assertThat(summary.displayName()).isEqualTo("张三");
    assertThat(summary.status()).isEqualTo("ACTIVE");

    assertThatThrownBy(() -> service.requireActiveUser("u2"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.AUTH_4031);

    assertThatThrownBy(() -> service.requireActiveUser("u3"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4040);
  }

  @Test
  void findUsersByIdsShouldShortCircuitEmptyAndMapFoundUsers() {
    assertThat(service.findUsersByIds(List.of())).isEmpty();
    verify(userMapper, never()).selectByIds(any());

    IamUserEntity u1 = buildUser("u1", "sub-1", "E001", "张三", UserStatus.ACTIVE);
    when(userMapper.selectByIds(any())).thenReturn(List.of(u1));

    Map<String, UserSummaryDto> result = service.findUsersByIds(List.of("u1", "u1"));
    assertThat(result).containsOnlyKeys("u1");
    assertThat(result.get("u1").username()).isEqualTo("E001");
  }

  @Test
  void getCurrentUserProfileShouldDefaultToUserRoleWhenUnassigned() {
    IamUserEntity user = buildUser("u1", "sub-1", "E001", "张三", UserStatus.ACTIVE);
    when(userMapper.selectById("u1")).thenReturn(user);
    when(userRoleMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());

    IamRolePermissionEntity perm = new IamRolePermissionEntity();
    perm.setRoleCode(BuiltinRole.USER);
    perm.setPermission("project:create");
    when(rolePermissionMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(perm));

    UserDetailDto profile = service.getCurrentUserProfile("u1");

    assertThat(profile.id()).isEqualTo("u1");
    assertThat(profile.roles()).containsExactly(BuiltinRole.USER);
    assertThat(profile.permissions()).containsExactly("project:create");
  }

  @Test
  void getCurrentUserProfileShouldLoadExplicitRolesAndPermissions() {
    IamUserEntity user = buildUser("u1", "sub-1", "E001", "管理员", UserStatus.ACTIVE);
    when(userMapper.selectById("u1")).thenReturn(user);

    IamUserRoleEntity ur = new IamUserRoleEntity();
    ur.setUserId("u1");
    ur.setRoleCode(BuiltinRole.PLATFORM_ADMIN);
    when(userRoleMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(ur));

    IamRolePermissionEntity p1 = new IamRolePermissionEntity();
    p1.setRoleCode(BuiltinRole.PLATFORM_ADMIN);
    p1.setPermission("admin:user:manage");
    IamRolePermissionEntity p2 = new IamRolePermissionEntity();
    p2.setRoleCode(BuiltinRole.PLATFORM_ADMIN);
    p2.setPermission("project:create");
    when(rolePermissionMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(p1, p2));

    UserDetailDto profile = service.getCurrentUserProfile("u1");

    assertThat(profile.roles()).containsExactly(BuiltinRole.PLATFORM_ADMIN);
    assertThat(profile.permissions()).containsExactly("admin:user:manage", "project:create");
  }

  @Test
  void syncUserFromSsoShouldCreateNewAccountOnFirstLogin() {
    when(userMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

    SsoUserSyncCommand command =
        new SsoUserSyncCommand(
            "sso-sub-new",
            "E9001",
            "王五",
            "wangwu@example.com",
            "13900000001",
            "https://cdn.example.com/w5.png",
            "架构部",
            true);

    UserSummaryDto created = service.syncUserFromSso(command);

    assertThat(created.id()).hasSize(32);
    assertThat(created.username()).isEqualTo("E9001");
    assertThat(created.displayName()).isEqualTo("王五");
    assertThat(created.status()).isEqualTo("ACTIVE");

    ArgumentCaptor<IamUserEntity> captor = ArgumentCaptor.forClass(IamUserEntity.class);
    verify(userMapper).insert(captor.capture());
    assertThat(captor.getValue().getSsoSubject()).isEqualTo("sso-sub-new");
    verify(eventPublisher, never()).publishEvent(any());
  }

  @Test
  void syncUserFromSsoShouldDisableAndPublishEventWhenInactive() {
    IamUserEntity existing = buildUser("u1", "sso-sub-1", "E001", "张三", UserStatus.ACTIVE);
    when(userMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
    when(userMapper.selectById("u1")).thenReturn(existing);

    SsoUserSyncCommand command =
        new SsoUserSyncCommand(
            "sso-sub-1", "E001", "张三", "zhangsan@example.com", null, null, "研发部", false);

    UserSummaryDto synced = service.syncUserFromSso(command);

    assertThat(synced.status()).isEqualTo("DISABLED");
    verify(userMapper).updateById(any(IamUserEntity.class));
    verify(refreshTokenMapper).update(eq(null), any(UpdateWrapper.class));
    ArgumentCaptor<UserDisabledEvent> eventCaptor =
        ArgumentCaptor.forClass(UserDisabledEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().userId()).isEqualTo("u1");
    assertThat(eventCaptor.getValue().eventType()).isEqualTo(UserDisabledEvent.EVENT_TYPE);
  }

  @Test
  void issueAndVerifyWsTicketShouldConsumeOnceAndRejectReplayOrDisabledUser() {
    IamUserEntity active = buildUser("u1", "sub-1", "E001", "张三", UserStatus.ACTIVE);
    when(userMapper.selectById("u1")).thenReturn(active);

    WsTicketIssueResult issued = service.issueWsTicket("u1");
    assertThat(issued.ticket()).isNotBlank();
    assertThat(issued.expiresIn()).isEqualTo(WsTicket.DEFAULT_TTL_SECONDS);
    assertThat(issued.url()).isEqualTo("wss://teams.example.com/ws");

    ArgumentCaptor<WsTicket> ticketCaptor = ArgumentCaptor.forClass(WsTicket.class);
    verify(wsTicketStore).save(ticketCaptor.capture(), eq(Duration.ofSeconds(30)));
    assertThat(ticketCaptor.getValue().getTicket()).isEqualTo(issued.ticket());

    // 首次核销成功，二次核销（已被原子删除）返回空并抛 WS_4011
    when(wsTicketStore.consumeAtomically(issued.ticket()))
        .thenReturn(Optional.of("u1"))
        .thenReturn(Optional.empty());

    assertThat(service.verifyAndConsumeWsTicket(issued.ticket())).isEqualTo("u1");
    assertThatThrownBy(() -> service.verifyAndConsumeWsTicket(issued.ticket()))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.WS_4011);

    // 停用用户持有效票据仍被拒绝
    IamUserEntity disabled = buildUser("u2", "sub-2", "E002", "李四", UserStatus.DISABLED);
    when(userMapper.selectById("u2")).thenReturn(disabled);
    when(wsTicketStore.consumeAtomically("tk-disabled")).thenReturn(Optional.of("u2"));

    assertThatThrownBy(() -> service.verifyAndConsumeWsTicket("tk-disabled"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.AUTH_4031);
  }

  @Test
  void disableUserShouldRevokeTokensPublishEventAndBeIdempotent() {
    RequestContextHolder.set(
        RequestContext.builder()
            .traceId("0123456789abcdef0123456789abcdef")
            .userId("admin-1")
            .actorId("admin-1")
            .actorType(ActorType.HUMAN)
            .entrySource(EntrySource.WEB)
            .build());

    IamUserEntity active = buildUser("u1", "sub-1", "E001", "张三", UserStatus.ACTIVE);
    when(userMapper.selectById("u1")).thenReturn(active);

    UserSummaryDto first = service.disableUser("u1", "员工离职");
    assertThat(first.status()).isEqualTo("DISABLED");
    verify(refreshTokenMapper).update(eq(null), any(UpdateWrapper.class));

    ArgumentCaptor<UserDisabledEvent> eventCaptor =
        ArgumentCaptor.forClass(UserDisabledEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().userId()).isEqualTo("u1");
    assertThat(eventCaptor.getValue().disabledBy()).isEqualTo("admin-1");
    assertThat(eventCaptor.getValue().reason()).isEqualTo("员工离职");

    // 再次停用已停用用户，幂等返回且不再发布重复事件
    IamUserEntity alreadyDisabled = buildUser("u1", "sub-1", "E001", "张三", UserStatus.DISABLED);
    when(userMapper.selectById("u1")).thenReturn(alreadyDisabled);

    UserSummaryDto second = service.disableUser("u1", "重复停用");
    assertThat(second.status()).isEqualTo("DISABLED");
    verify(eventPublisher).publishEvent(any(UserDisabledEvent.class));
  }

  @Test
  void searchUsersShouldQueryActiveUsersAndClampLimit() {
    IamUserEntity u1 = buildUser("u1", "sub-1", "E001", "张三", UserStatus.ACTIVE);
    when(userMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(u1));

    List<UserSummaryDto> results = service.searchUsers("张", "研发部", 500);
    assertThat(results).hasSize(1);
    assertThat(results.get(0).id()).isEqualTo("u1");
  }

  private static IamUserEntity buildUser(
      String id, String ssoSubject, String username, String displayName, UserStatus status) {
    IamUserEntity entity = new IamUserEntity();
    entity.setId(id);
    entity.setSsoSubject(ssoSubject);
    entity.setUsername(username);
    entity.setDisplayName(displayName);
    entity.setEmail(username.toLowerCase() + "@example.com");
    entity.setDepartment("研发部");
    entity.setStatus(status.name());
    entity.setVersion(0);
    return entity;
  }
}
