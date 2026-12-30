package com.cimi.teams.platform.security.context;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.Objects;
import java.util.Optional;

/**
 * 认证主体与平台请求上下文桥接器。
 *
 * <p>在 Spring Security 完成认证后，将 {@link TeamsPrincipal} 中的 {@code userId}、{@code actorId} 与 {@code
 * actorType} 合并写入 {@link RequestContextHolder}，同时保留已有的 {@code traceId}、{@code projectId}、{@code
 * teamId}、{@code entrySource} 与 {@code clientIp}。
 */
public class PrincipalContextBridge {

  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造主体上下文桥接器。
   *
   * @param currentUserResolver 当前用户解析器
   */
  public PrincipalContextBridge(CurrentUserResolver currentUserResolver) {
    this.currentUserResolver =
        Objects.requireNonNull(currentUserResolver, "currentUserResolver must not be null");
  }

  /**
   * 将当前认证主体合并写入线程 {@link RequestContextHolder}。
   *
   * @return 合并后的 {@link RequestContext}；未认证时返回 {@link Optional#empty()}
   */
  public Optional<RequestContext> enrichCurrentContext() {
    Optional<TeamsPrincipal> principalOpt = currentUserResolver.resolve();
    if (principalOpt.isEmpty()) {
      return Optional.empty();
    }
    RequestContext enriched = buildContext(principalOpt.get(), RequestContextHolder.getOrNull());
    RequestContextHolder.set(enriched);
    return Optional.of(enriched);
  }

  /**
   * 基于认证主体与已有上下文构造合并后的不可变 {@link RequestContext}。
   *
   * @param principal 认证主体，不能为空
   * @param base 已有上下文，可为空
   * @return 合并后的 {@link RequestContext}
   */
  public RequestContext buildContext(TeamsPrincipal principal, RequestContext base) {
    Objects.requireNonNull(principal, "principal must not be null");
    String traceId =
        (base != null && base.traceId() != null && !base.traceId().isBlank())
            ? base.traceId()
            : IdGenerator.nextId();
    String userId = principal.actorType() == ActorType.HUMAN ? principal.userId() : null;
    return RequestContext.builder()
        .traceId(traceId)
        .userId(userId)
        .actorId(principal.userId())
        .actorType(principal.actorType())
        .projectId(base == null ? null : base.projectId())
        .teamId(base == null ? null : base.teamId())
        .entrySource(base == null ? EntrySource.WEB : base.entrySource())
        .clientIp(base == null ? null : base.clientIp())
        .build();
  }
}
