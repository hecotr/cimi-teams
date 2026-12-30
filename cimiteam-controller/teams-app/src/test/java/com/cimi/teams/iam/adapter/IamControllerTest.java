package com.cimi.teams.iam.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.iam.api.UserDetailDto;
import com.cimi.teams.iam.api.UserSummaryDto;
import com.cimi.teams.iam.api.WsTicketIssueResult;
import com.cimi.teams.iam.application.IamApplicationService;
import com.cimi.teams.iam.domain.BuiltinRole;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.permission.DefaultTeamsPermissionEvaluator;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link AuthController} 与 {@link UserController} 路径、权限与参数校验测试。 */
class IamControllerTest {

  private IamApplicationService iamService;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    iamService = mock(IamApplicationService.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    DefaultTeamsPermissionEvaluator permissionEvaluator =
        new DefaultTeamsPermissionEvaluator(null, null);

    AuthController authController = new AuthController(iamService, currentUserResolver);
    UserController userController =
        new UserController(iamService, currentUserResolver, permissionEvaluator);

    mockMvc =
        MockMvcBuilders.standaloneSetup(authController, userController)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void controllersShouldBeAnnotatedWithApiRoleCondition() {
    ConditionalOnTeamsRole authRole =
        AuthController.class.getAnnotation(ConditionalOnTeamsRole.class);
    ConditionalOnTeamsRole userRole =
        UserController.class.getAnnotation(ConditionalOnTeamsRole.class);
    assertThat(authRole).isNotNull();
    assertThat(authRole.value()).isEqualTo(TeamsRole.API);
    assertThat(userRole).isNotNull();
    assertThat(userRole.value()).isEqualTo(TeamsRole.API);
  }

  @Test
  void authMeEndpointsShouldReturnCurrentUserProfile() throws Exception {
    TeamsPrincipal principal =
        new TeamsPrincipal("u1", "E001", "张三", ActorType.HUMAN, Set.of(BuiltinRole.USER));
    when(currentUserResolver.requireCurrentUser()).thenReturn(principal);
    when(iamService.getCurrentUserProfile("u1"))
        .thenReturn(
            new UserDetailDto(
                "u1",
                "E001",
                "张三",
                "zhangsan@example.com",
                null,
                null,
                "研发部",
                "ACTIVE",
                List.of("USER"),
                List.of("project:create"),
                null,
                null));

    mockMvc
        .perform(get("/api/v1/auth/me"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("u1"))
        .andExpect(jsonPath("$.data.roles[0]").value("USER"));

    mockMvc
        .perform(get("/api/v1/me"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.displayName").value("张三"));
  }

  @Test
  void authWsTicketEndpointsShouldIssueTicket() throws Exception {
    TeamsPrincipal principal =
        new TeamsPrincipal("u1", "E001", "张三", ActorType.HUMAN, Set.of(BuiltinRole.USER));
    when(currentUserResolver.requireCurrentUser()).thenReturn(principal);
    when(iamService.issueWsTicket("u1"))
        .thenReturn(new WsTicketIssueResult("tk-abc", 30L, "wss://teams.example.com/ws"));

    mockMvc
        .perform(post("/api/v1/auth/ws-ticket"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.ticket").value("tk-abc"))
        .andExpect(jsonPath("$.data.expiresIn").value(30));

    mockMvc
        .perform(post("/api/v1/ws/ticket"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.url").value("wss://teams.example.com/ws"));
  }

  @Test
  void unauthenticatedRequestShouldReturn401() throws Exception {
    when(currentUserResolver.requireCurrentUser())
        .thenThrow(new BizException(CommonErrorCode.COMMON_4010, "未登录"));

    mockMvc
        .perform(get("/api/v1/auth/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("COMMON_4010"));
  }

  @Test
  void userSearchAndDetailShouldReturnExpectedData() throws Exception {
    TeamsPrincipal principal =
        new TeamsPrincipal("u1", "E001", "张三", ActorType.HUMAN, Set.of(BuiltinRole.USER));
    when(currentUserResolver.requireCurrentUser()).thenReturn(principal);
    when(iamService.searchUsers("张", "研发部", 10))
        .thenReturn(
            List.of(
                new UserSummaryDto(
                    "u1", "E001", "张三", "zhangsan@example.com", null, null, "研发部", "ACTIVE")));
    when(iamService.getUserDetail("u1"))
        .thenReturn(
            new UserDetailDto(
                "u1",
                "E001",
                "张三",
                "zhangsan@example.com",
                null,
                null,
                "研发部",
                "ACTIVE",
                List.of("USER"),
                List.of("project:create"),
                null,
                null));

    mockMvc
        .perform(
            get("/api/v1/users")
                .param("keyword", "张")
                .param("department", "研发部")
                .param("limit", "10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data[0].username").value("E001"));

    mockMvc
        .perform(get("/api/v1/users/u1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("u1"));
  }

  @Test
  void disableUserShouldEnforceAdminRoleAndValidateReasonLength() throws Exception {
    // 普通用户无权停用他人
    TeamsPrincipal normalUser =
        new TeamsPrincipal("u1", "E001", "张三", ActorType.HUMAN, Set.of(BuiltinRole.USER));
    when(currentUserResolver.requireCurrentUser()).thenReturn(normalUser);

    mockMvc
        .perform(
            post("/api/v1/users/u2:disable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"离职\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("COMMON_4030"));

    // 平台管理员成功停用
    TeamsPrincipal admin =
        new TeamsPrincipal(
            "admin1", "A001", "管理员", ActorType.HUMAN, Set.of(BuiltinRole.PLATFORM_ADMIN));
    when(currentUserResolver.requireCurrentUser()).thenReturn(admin);
    when(iamService.disableUser("u2", "员工离职"))
        .thenReturn(
            new UserSummaryDto(
                "u2", "E002", "李四", "lisi@example.com", null, null, "研发部", "DISABLED"));

    mockMvc
        .perform(
            post("/api/v1/users/u2:disable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"员工离职\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.status").value("DISABLED"));
    verify(iamService).disableUser("u2", "员工离职");

    // reason 超长（>256）参数校验失败
    String tooLongReason = "a".repeat(300);
    mockMvc
        .perform(
            post("/api/v1/users/u2:disable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"" + tooLongReason + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("COMMON_4000"));
  }
}
