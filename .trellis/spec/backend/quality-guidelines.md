# Quality Guidelines

> Code quality standards for the Java backend (`cimiteam-controller/`).

## Overview

Every change must pass `./mvnw verify` with JDK 17. It runs Spotless check, unit tests, architecture tests, and Testcontainers ITs. Docker must be running for the ITs. `./mvnw verify -DskipITs` is the quick loop.

## Forbidden Patterns

- Reaching into another business module's non-`api` package. `ModularityTest` (`ApplicationModules.verify()`) fails the build.
- Spring, MyBatis-Plus or Kafka imports in any `..domain..` package. `ArchitectureTest` fails the build.
- Reading `teams.roles` directly. Use `@ConditionalOnTeamsRole`.
- Copying `.proto` files into the Java tree. `teams-contracts` compiles `contracts/proto` in place.
- Making `teams-app` an executable-only jar. `spring-boot-maven-plugin` uses `classifier=exec`, so `teams-it` can depend on the plain jar.
- Overriding versions that Spring Boot already manages (protobuf, grpc-java, protobuf-maven-plugin, Testcontainers, Kafka, Flyway). Add a property in the parent POM only for libraries Boot does not manage.

## Required Patterns

- Format with `./mvnw spotless:apply` (google-java-format) before committing.
- Parse configuration at the boundary and fail startup on bad values. Example: `TeamsRole.parse` rejects unknown roles.
- Every new third-party dependency gets its version in the parent `dependencyManagement`, never in a child POM.

## Testing Requirements

- Assert observable behavior. Example: `TeamsRoleConditionTest` checks which beans exist for each `teams.roles` value.
- A context-level change (new starter, new auto-configuration) needs `ApplicationStartupIT` to stay green, because classpath conflicts only show up at startup.

## Known Pitfalls

- **WireMock 3.x vs MCP.** `wiremock-jetty12` pulls `com.networknt:json-schema-validator` 1.5.9, which wins over the 3.0.8 that the MCP SDK needs. The MCP server then fails with `NoClassDefFoundError: com/networknt/schema/dialect/Dialects`. If you add WireMock, exclude its validator and rerun `ApplicationStartupIT`.
- **`resilience4j-bom` 2.4.0 does not manage `resilience4j-spring-boot4`.** Its version is declared in the parent POM.
- **Boot 4 moved test classes.** `LocalServerPort` is `org.springframework.boot.test.web.server.LocalServerPort`.
- **db-scheduler 17.3.0** logs an `@AutoConfigureAfter` introspection warning under Boot 4. The warning is harmless; upgrade once a Boot 4 build ships.
