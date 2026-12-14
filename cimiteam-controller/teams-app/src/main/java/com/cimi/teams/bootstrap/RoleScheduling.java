package com.cimi.teams.bootstrap;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@ConditionalOnTeamsRole(TeamsRole.SCHEDULER)
@EnableScheduling
class RoleScheduling {}
