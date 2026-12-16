# Directory Structure

> How the Java backend (`cimiteam-controller/`) is organized.

## Overview

The backend is a modular monolith. One Maven reactor in `cimiteam-controller/`, one deployable Spring Boot app, business modules as Spring Modulith packages. Architecture source: `docs/architecture/java/backend-java-imple.md` chapters 3, 5, 6, 7.

## Directory Layout

```
cimiteam-controller/
├── pom.xml                      parent: Boot 4.2 parent, BOM imports, version properties, Spotless
├── docker-compose.yml           local PostgreSQL 16, Redis 7, Kafka (KRaft)
├── teams-contracts/             generates Java from ../../contracts/proto (never copy .proto here)
├── teams-platform/
│   └── platform-{core,web,data,messaging,security,statemachine,scheduler,expression,observability}/
├── teams-app/                   the only Spring Boot app
│   └── src/main/java/com/cimi/teams/
│       ├── TeamsApplication.java
│       ├── bootstrap/           role wiring (TeamsRole, @ConditionalOnTeamsRole), SecurityConfig
│       └── <module>/            27 business modules, one per backend-java-imple.md 6.1 row
└── teams-it/                    *IT tests run by failsafe against Testcontainers
```

## Module Organization

- A business module is a top-level package `com.cimi.teams.<module>` with a `package-info.java` annotated `@ApplicationModule(displayName = ...)`.
- Inside a module, use the hexagonal layout from backend-java-imple.md 5.2. Create a sub-package only when its first class appears:
  - `api/`: what other modules may use (facades, DTO records, domain events)
  - `application/`: use cases and transaction boundaries
  - `domain/`: plain Java, no Spring, MyBatis-Plus or Kafka imports
  - `infrastructure/`: mappers and outbound adapters
  - `adapter/`: REST, MCP and gRPC entry points
- Other modules may only reference a module's root package or `api`. Reverse notifications go through domain events.
- Platform code lives in `com.cimi.teams.platform.<name>` inside its own Maven module. It never depends on `teams-app`; Maven enforces that.
- Inbound components that belong to a runtime role are annotated `@ConditionalOnTeamsRole(TeamsRole.X)`. Never read `teams.roles` anywhere else.

## Naming Conventions

- Maven artifactIds: `teams-*` for top-level modules, `platform-*` for platform modules.
- Package root `com.cimi.teams`. Generated gRPC code: `com.cimi.teams.contracts.worker.v1` (set by `java_package` in the proto).
- Integration tests end in `IT` and live in `teams-it`. Unit and architecture tests end in `Test` and live next to the code.

## Examples

- Role-gated wiring: `teams-app/src/main/java/com/cimi/teams/bootstrap/ConditionalOnTeamsRole.java`
- Module boundary test: `teams-app/src/test/java/com/cimi/teams/ModularityTest.java`
