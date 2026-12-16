package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import java.util.Objects;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * 原生 Spring WebSocket 网关配置（{@code phase1-api.md §17}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#GATEWAY} 角色时装配，注册 {@code /ws} 端点。
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
@ConditionalOnTeamsRole(TeamsRole.GATEWAY)
public class ImWebSocketConfig implements WebSocketConfigurer {

  /** WebSocket 接入路径。 */
  public static final String WS_ENDPOINT = "/ws";

  private final ImWebSocketHandler webSocketHandler;

  /**
   * 构造 WebSocket 网关配置。
   *
   * @param webSocketHandler WebSocket 帧处理器
   */
  public ImWebSocketConfig(ImWebSocketHandler webSocketHandler) {
    this.webSocketHandler =
        Objects.requireNonNull(webSocketHandler, "webSocketHandler must not be null");
  }

  @Override
  public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
    registry.addHandler(webSocketHandler, WS_ENDPOINT).setAllowedOriginPatterns("*");
  }
}
