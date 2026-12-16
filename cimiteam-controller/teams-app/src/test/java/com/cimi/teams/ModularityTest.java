package com.cimi.teams;

import com.tngtech.archunit.core.domain.JavaClass;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTest {

  static final ApplicationModules MODULES =
      ApplicationModules.of(
          TeamsApplication.class,
          JavaClass.Predicates.resideInAnyPackage(
              "com.cimi.teams.platform..", "com.cimi.teams.contracts.."));

  @Test
  void businessModulesRespectBoundaries() {
    MODULES.verify();
  }
}
