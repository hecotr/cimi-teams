package com.cimi.teams.platform.security.context;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * 当前登录主体解析器。
 *
 * <p>从 Spring {@link SecurityContextHolder} 解析 {@link TeamsPrincipal}，兼容生产 OAuth2 Resource Server
 * JWT 令牌以及本地开发/测试环境中的 {@link TeamsPrincipal}、{@link UserDetails} 或字符串 Principal。
 */
public class CurrentUserResolver {

  private static final String ROLE_PREFIX = "ROLE_";
  private static final String CLAIM_USER_ID = "user_id";
  private static final String CLAIM_UID = "uid";
  private static final String CLAIM_PREFERRED_USERNAME = "preferred_username";
  private static final String CLAIM_USERNAME = "username";
  private static final String CLAIM_NAME = "name";
  private static final String CLAIM_DISPLAY_NAME = "display_name";
  private static final String CLAIM_ACTOR_TYPE = "actor_type";
  private static final String CLAIM_ROLES = "roles";

  /**
   * 从当前线程的 {@link SecurityContextHolder} 解析认证主体。
   *
   * @return 当前认证主体，未认证或匿名访问时返回 {@link Optional#empty()}
   */
  public Optional<TeamsPrincipal> resolve() {
    SecurityContext securityContext = SecurityContextHolder.getContext();
    if (securityContext == null) {
      return Optional.empty();
    }
    return resolve(securityContext.getAuthentication());
  }

  /**
   * 从指定 {@link Authentication} 对象解析 {@link TeamsPrincipal}。
   *
   * @param authentication Spring Security 认证对象
   * @return 认证主体，未认证或匿名时返回 {@link Optional#empty()}
   */
  public Optional<TeamsPrincipal> resolve(Authentication authentication) {
    if (authentication == null
        || !authentication.isAuthenticated()
        || authentication instanceof AnonymousAuthenticationToken) {
      return Optional.empty();
    }

    Object principal = authentication.getPrincipal();
    if (principal instanceof TeamsPrincipal teamsPrincipal) {
      return Optional.of(teamsPrincipal);
    }
    if (authentication instanceof JwtAuthenticationToken jwtAuth) {
      return Optional.of(fromJwt(jwtAuth.getToken(), authentication.getAuthorities()));
    }
    if (principal instanceof Jwt jwt) {
      return Optional.of(fromJwt(jwt, authentication.getAuthorities()));
    }
    if (principal instanceof UserDetails userDetails) {
      String username = userDetails.getUsername();
      return Optional.of(
          new TeamsPrincipal(
              username,
              username,
              username,
              ActorType.HUMAN,
              extractRolesFromAuthorities(authentication.getAuthorities())));
    }
    String name = authentication.getName();
    if (name == null || name.isBlank()) {
      return Optional.empty();
    }
    return Optional.of(
        new TeamsPrincipal(
            name,
            name,
            name,
            ActorType.HUMAN,
            extractRolesFromAuthorities(authentication.getAuthorities())));
  }

  /**
   * 获取当前必须存在的认证主体，未登录时抛出 {@link CommonErrorCode#COMMON_4010}。
   *
   * @return 当前认证主体
   * @throws BizException 未认证时抛出
   */
  public TeamsPrincipal requireCurrentUser() {
    return resolve()
        .orElseThrow(
            () ->
                new BizException(
                    CommonErrorCode.COMMON_4010, CommonErrorCode.COMMON_4010.defaultMessage()));
  }

  private static TeamsPrincipal fromJwt(
      Jwt jwt, Collection<? extends GrantedAuthority> authorities) {
    String subject = jwt.getSubject();
    String userId =
        firstNonBlank(
            jwt.getClaimAsString(CLAIM_USER_ID), jwt.getClaimAsString(CLAIM_UID), subject);
    String username =
        firstNonBlank(
            jwt.getClaimAsString(CLAIM_PREFERRED_USERNAME),
            jwt.getClaimAsString(CLAIM_USERNAME),
            subject,
            userId);
    String displayName =
        firstNonBlank(
            jwt.getClaimAsString(CLAIM_NAME), jwt.getClaimAsString(CLAIM_DISPLAY_NAME), username);
    ActorType actorType = parseActorType(jwt.getClaimAsString(CLAIM_ACTOR_TYPE));

    Set<String> roles = new LinkedHashSet<>(extractRolesFromAuthorities(authorities));
    Object rolesClaim = jwt.getClaims().get(CLAIM_ROLES);
    if (rolesClaim instanceof Collection<?> claimRoles) {
      for (Object item : claimRoles) {
        if (item != null) {
          String role = normalizeRole(item.toString());
          if (!role.isBlank()) {
            roles.add(role);
          }
        }
      }
    }
    return new TeamsPrincipal(userId, username, displayName, actorType, roles);
  }

  private static Set<String> extractRolesFromAuthorities(
      Collection<? extends GrantedAuthority> authorities) {
    if (authorities == null || authorities.isEmpty()) {
      return Set.of();
    }
    Set<String> roles = new LinkedHashSet<>();
    for (GrantedAuthority authority : authorities) {
      if (authority != null && authority.getAuthority() != null) {
        String normalized = normalizeRole(authority.getAuthority());
        if (!normalized.isBlank()) {
          roles.add(normalized);
        }
      }
    }
    return roles;
  }

  private static String normalizeRole(String raw) {
    String trimmed = raw.trim();
    if (trimmed.startsWith(ROLE_PREFIX)) {
      return trimmed.substring(ROLE_PREFIX.length());
    }
    return trimmed;
  }

  private static ActorType parseActorType(String raw) {
    if (raw == null || raw.isBlank()) {
      return ActorType.HUMAN;
    }
    try {
      return ActorType.valueOf(raw.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      return ActorType.HUMAN;
    }
  }

  private static String firstNonBlank(String... candidates) {
    for (String candidate : candidates) {
      if (candidate != null && !candidate.isBlank()) {
        return candidate;
      }
    }
    return null;
  }
}
