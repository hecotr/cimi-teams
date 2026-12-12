package com.cimi.teams.context.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.context.api.ContextFacade;
import com.cimi.teams.context.api.ConversationContextDto;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 共享上下文 REST 控制器（CX-001 / CX-002）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配，提供会话聚合上下文查询入口。
 */
@RestController
@RequestMapping("/api/v1/conversations")
@ConditionalOnTeamsRole(TeamsRole.API)
public class ContextController {

  private final ContextFacade contextFacade;
  private final CurrentUserResolver currentUserResolver;

  /**
   * 构造共享上下文控制器。
   *
   * @param contextFacade 共享上下文门面
   * @param currentUserResolver 当前登录主体解析器
   */
  public ContextController(ContextFacade contextFacade, CurrentUserResolver currentUserResolver) {
    this.contextFacade = Objects.requireNonNull(contextFacade);
    this.currentUserResolver = Objects.requireNonNull(currentUserResolver);
  }

  /**
   * 查询指定会话的共享上下文聚合视图（包含最新有效分段摘要及会话级上下文条目）。
   *
   * @param id 会话 ID
   * @return 会话聚合上下文响应
   */
  @GetMapping("/{id}/context")
  public ApiResponse<ConversationContextDto> getConversationContext(@PathVariable("id") String id) {
    currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(contextFacade.getConversationContext(id));
  }
}
