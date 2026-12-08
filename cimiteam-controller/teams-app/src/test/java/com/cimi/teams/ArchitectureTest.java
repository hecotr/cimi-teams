package com.cimi.teams;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.cimi.teams", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule domainDoesNotDependOnFrameworks =
      noClasses()
          .that()
          .resideInAPackage("com.cimi.teams..domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("org.springframework..", "com.baomidou..", "org.apache.kafka..")
          .allowEmptyShould(true);
}
