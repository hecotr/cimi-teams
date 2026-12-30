package com.cimi.teams.bootstrap;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.grpc.server.security.AuthenticationProcessInterceptor;
import org.springframework.grpc.server.security.GrpcSecurity;
import org.springframework.security.config.Customizer;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = "spring.grpc.server.enabled",
    havingValue = "true",
    matchIfMissing = true)
class WorkerSecurity {
  @Bean
  @GlobalServerInterceptor
  AuthenticationProcessInterceptor workerAuthentication(GrpcSecurity grpc) throws Exception {
    grpc.authorizeRequests(requests -> requests.allRequests().hasAuthority("SCOPE_teams.worker"));
    grpc.oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()));
    return grpc.build();
  }
}
