package com.cimi.teams.bootstrap;

import java.util.List;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

class TeamsRoleCondition implements Condition {

  @Override
  public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
    TeamsRole required =
        (TeamsRole)
            metadata.getAnnotationAttributes(ConditionalOnTeamsRole.class.getName()).get("value");
    List<String> configured =
        Binder.get(context.getEnvironment())
            .bind(TeamsRole.PROPERTY, Bindable.listOf(String.class))
            .orElse(List.of());
    return TeamsRole.parse(configured).contains(required);
  }
}
