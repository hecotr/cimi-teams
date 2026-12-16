package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Spring AI MCP Server 工具回调注册配置（仅在 {@link TeamsRole#CORE} 角色实例启用）。 */
@Configuration
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class TeamsMcpToolConfig {

  /**
   * 将 {@link TeamsMcpToolService} 中标注 {@code @Tool} 的方法注册为 MCP Server 可发现的工具集合。
   *
   * @param teamsMcpToolService MCP 工具服务实例
   * @return {@link ToolCallbackProvider}
   */
  @Bean
  public ToolCallbackProvider teamsMcpToolCallbackProvider(
      TeamsMcpToolService teamsMcpToolService, ContextTools contextTools) {
    return MethodToolCallbackProvider.builder()
        .toolObjects(teamsMcpToolService, contextTools)
        .build();
  }
}
