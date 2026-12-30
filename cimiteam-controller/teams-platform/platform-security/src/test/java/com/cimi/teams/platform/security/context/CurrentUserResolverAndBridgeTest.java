package com.cimi.teams.platform.security.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.security.config.PlatformSecurityAutoConfiguration;
import com.cimi.teams.platform.security.permission.TeamsPermissionEvaluator;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

class CurrentUserResolverAndBridgeTest {

  private final CurrentUserResolver resolver = new CurrentUserResolver();
  private final PrincipalContextBridge bridge = new PrincipalContextBridge(resolver);

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
    RequestContextHolder.clear();
  }

  @Test
  void resolvesPrincipalFromJwtAuthenticationToken() {
    Jwt jwt =
        new Jwt(
            "token-value",
            Instant.now(),
            Instant.now().plusSeconds(1800),
            Map.of("alg", "RS256"),
            Map.of(
                "sub", "sso-sub-1",
                "user_id", "u-100",
                "preferred_username", "zhangsan",
                "name", "张三",
                "roles", List.of("ADMIN", "USER")));
    JwtAuthenticationToken auth =
        new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_AUDITOR")));
    SecurityContextHolder.getContext().setAuthentication(auth);

    TeamsPrincipal principal = resolver.requireCurrentUser();

    assertThat(principal.userId()).isEqualTo("u-100");
    assertThat(principal.username()).isEqualTo("zhangsan");
    assertThat(principal.displayName()).isEqualTo("张三");
    assertThat(principal.actorType()).isEqualTo(ActorType.HUMAN);
    assertThat(principal.roles()).containsExactlyInAnyOrder("ADMIN", "USER", "AUDITOR");
  }

  @Test
  void resolvesPrincipalFromUserDetailsAuthentication() {
    User userDetails =
        new User("dev-user", "N/A", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    UsernamePasswordAuthenticationToken auth =
        new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    SecurityContextHolder.getContext().setAuthentication(auth);

    Optional<TeamsPrincipal> principal = resolver.resolve();

    assertThat(principal).isPresent();
    assertThat(principal.get().userId()).isEqualTo("dev-user");
    assertThat(principal.get().roles()).containsExactly("USER");
  }

  @Test
  void returnsEmptyForAnonymousOrUnauthenticatedAndRequireThrows4010() {
    AnonymousAuthenticationToken anonymous =
        new AnonymousAuthenticationToken(
            "anon-key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS")));
    SecurityContextHolder.getContext().setAuthentication(anonymous);

    assertThat(resolver.resolve()).isEmpty();
    assertThatThrownBy(resolver::requireCurrentUser)
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4010);
  }

  @Test
  void bridgeEnrichesExistingRequestContextWithoutLosingTraceAndScope() {
    TeamsPrincipal principal =
        new TeamsPrincipal("u-200", "wangwu", "王五", ActorType.HUMAN, Set.of("USER"));
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));

    RequestContext base =
        RequestContext.builder()
            .traceId("trace-bridge-1")
            .projectId("proj-8")
            .teamId("team-3")
            .entrySource(EntrySource.WEB)
            .clientIp("192.168.1.10")
            .build();
    RequestContextHolder.set(base);

    Optional<RequestContext> enriched = bridge.enrichCurrentContext();

    assertThat(enriched).isPresent();
    RequestContext current = RequestContextHolder.require();
    assertThat(current.traceId()).isEqualTo("trace-bridge-1");
    assertThat(current.projectId()).isEqualTo("proj-8");
    assertThat(current.teamId()).isEqualTo("team-3");
    assertThat(current.entrySource()).isEqualTo(EntrySource.WEB);
    assertThat(current.clientIp()).isEqualTo("192.168.1.10");
    assertThat(current.userId()).isEqualTo("u-200");
    assertThat(current.actorId()).isEqualTo("u-200");
    assertThat(current.actorType()).isEqualTo(ActorType.HUMAN);
  }

  @Test
  void autoConfigurationRegistersSecurityHelpersWithoutSecurityFilterChainConflict() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(PlatformSecurityAutoConfiguration.class))
        .run(
            context -> {
              assertThat(context).hasSingleBean(CurrentUserResolver.class);
              assertThat(context).hasSingleBean(PrincipalContextBridge.class);
              assertThat(context).hasSingleBean(TeamsPermissionEvaluator.class);
              assertThat(context).doesNotHaveBean(SecurityFilterChain.class);
            });
  }
}
