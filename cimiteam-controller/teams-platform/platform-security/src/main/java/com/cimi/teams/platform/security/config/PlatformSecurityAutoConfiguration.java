package com.cimi.teams.platform.security.config;

import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.context.PrincipalContextBridge;
import com.cimi.teams.platform.security.permission.DefaultTeamsPermissionEvaluator;
import com.cimi.teams.platform.security.permission.ProjectAccessStrategy;
import com.cimi.teams.platform.security.permission.TeamAccessStrategy;
import com.cimi.teams.platform.security.permission.TeamsPermissionEvaluator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * {@code platform-security} 自动配置类。
 *
 * <p>仅注册认证主体解析器、上下文桥接器与权限评估器，不声明 {@code SecurityFilterChain}，避免与 {@code teams-app} 中的 {@code
 * SecurityConfig} 冲突。
 */
@AutoConfiguration
public class PlatformSecurityAutoConfiguration {

  /**
   * 注册当前认证主体解析器。
   *
   * @return {@link CurrentUserResolver} 实例
   */
  @Bean
  @ConditionalOnMissingBean
  public CurrentUserResolver currentUserResolver() {
    return new CurrentUserResolver();
  }

  /**
   * 注册认证主体与请求上下文桥接器。
   *
   * @param currentUserResolver 当前用户解析器
   * @return {@link PrincipalContextBridge} 实例
   */
  @Bean
  @ConditionalOnMissingBean
  public PrincipalContextBridge principalContextBridge(CurrentUserResolver currentUserResolver) {
    return new PrincipalContextBridge(currentUserResolver);
  }

  /**
   * 注册平台统一权限评估器，自动装配业务模块提供的项目与团队访问策略。
   *
   * @param projectStrategyProvider 项目权限策略提供者（可选）
   * @param teamStrategyProvider 团队权限策略提供者（可选）
   * @return {@link TeamsPermissionEvaluator} 实例
   */
  @Bean
  @ConditionalOnMissingBean(TeamsPermissionEvaluator.class)
  public TeamsPermissionEvaluator teamsPermissionEvaluator(
      ObjectProvider<ProjectAccessStrategy> projectStrategyProvider,
      ObjectProvider<TeamAccessStrategy> teamStrategyProvider) {
    return new DefaultTeamsPermissionEvaluator(
        projectStrategyProvider.getIfAvailable(), teamStrategyProvider.getIfAvailable());
  }
}
