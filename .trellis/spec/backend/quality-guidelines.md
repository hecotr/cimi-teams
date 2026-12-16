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

## Stage exit hooks

1. **Scope.** Check the exit expression on ADVANCE and terminal completion after mandatory gates pass.
2. **Signature.** `POST /api/v1/tasks/{taskId}/stage/skip-hook?revision=0` accepts `{"reason":"Manually reviewed"}` and returns `ApiResponse<TaskStages.View>`.
3. **Contract.** Match task, workflow version, stage index and revision under the task row lock. A skip increments the revision and records SKIPPED against the new revision in the same transaction. The positive `teams.stage-hook.timeout-ms` setting defaults to 1000.
4. **Validation.** Blank or oversized (>256) reason → COMMON_4000. Non-owner → COMMON_4030. Stale revision, no matching failure or timeout on exit → COMMON_4090.
5. **Cases.** A passing check advances normally. A blocked owner can retry or authorize an exception. A rollback invalidates the previous exception.
6. **Tests.** StageHookRunnerTest checks timeout and retry. Phase1EndToEndSmokeIT checks authorization, revision changes and persisted reasons.
7. **Pitfall.** Use REQUIRES_NEW for failed evaluations so evidence survives rollback. Use MANDATORY for skip authorization so a failed update cannot leave an active exception.

## Integration test teardown

For class-scoped PostgreSQL containers managed by JUnit, put `@Testcontainers` before `@SpringBootTest` and use `@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)`. Spring Modulith queries PostgreSQL during context shutdown. A cached context can outlive the database and stall the fork for 30 seconds. After `./mvnw clean verify`, check for forced JVM termination and Failsafe dump files even when Maven reports success.

## Verification dispatch (V27)

1. **Scope.** Dispatch independent VERIFICATION records to active reviewers. Keep task status notifications and ordinary mentions independent.
2. **Signatures.** Approval publishes `VerificationRequested(verificationId, taskId, teamId)` on first submission. IM reads `contextRefs.verificationId` from a persisted, readable human message. The router must select EXPLICIT_MENTION.
3. **Contract.** Resolve the pending record in the same team and task conversation. Use `VERIFY:<recordId>:<memberId>` for mailbox deduplication. Store SUBSCRIPTION or MENTION and its source ID in `mb_verification_source`. TriggerItem fields 7 and 8 carry input artifact version IDs and round.
4. **Validation.** Require active agents, a schedulable task and inputs belonging to its root. Unmatched mentions keep ordinary routing. Decisions cancel READY items for only the matching record.
5. **Cases.** Replayed events preserve one source row. A matching mention adds provenance. A new round gets another dispatch. A reference in another conversation cannot attach to the record.
6. **Tests.** Phase1EndToEndSmokeIT checks concurrent dispatch, ordinary mentions, version isolation and cancellation. MailboxGrpcServicesTest checks the wire fields.
7. **Pitfall.** Hold the PostgreSQL transaction advisory lock for the verification ID through source insertion, mailbox enqueue and Outbox publication. The decision listener takes the same lock. A pre-insert existence check alone races.

## Definition drafts and task policy (V28)

1. **Scope.** Active team owners manage one editable draft. Published versions remain immutable.
2. **Signatures.** Under `/api/v1/teams/{teamId}/collab-definition/versions`, PUT or GET or DELETE `/draft`, POST `/{versionId}/copy`, POST `/preview`, POST `/draft/publish`.
3. **Contract.** PUT returns revision and input. Supply the returned revision on edits, deletion and publication. Preview returns autonomy and defaults. A missing policy action inherits its prior roles. An empty list denies the action. An omitted taskDefaults object inherits both fields.
4. **Validation.** Unknown actions, invalid roles and invalid acceptance modes fail publication with COMMON_4000. Denied actions use COMMON_4030. Missing drafts use COMMON_4040. Stale revisions and stale expectedVersion use COMMON_4090.
5. **Cases.** Publishing a valid draft consumes it. A rejected publication retains the draft. Subtasks inherit the parent version even when a new workflow was published. Inline assignment and dependencies require their own permissions.
6. **Tests.** WorkflowControllerTest checks authenticated routes and JSON binding. Phase1EndToEndSmokeIT checks revision conflicts, rollback, old and new task behavior, role gates and overrides.
7. **Pitfall.** Persist the exact workflow version used to authorize creation in the task INSERT. Reloading the effective version from a later event can attach a different policy. Keep workflow_version_id immutable on ordinary updates.

## Session snapshots and roundtables (V29)

1. **Scope.** Resolve message routing, guard thresholds, claim concurrency and Worker instructions from the session version. Task sessions inherit the root workflow even if created after a later publication.
2. **Signatures.** Use SessionFacade.forMessage(teamId, conversationId, sessionId) and DefinitionFacade.versionForTeam(teamId, versionId). GET /api/v1/team-sessions/{id}/roundtable reads state. POST the same path with /stop to stop.
3. **Contract.** ROUNDTABLE requires ordered distinct active agent IDs and positive rounds. Lock rt_roundtable by session ID. Keep turn advancement, cancellation of stale READY items and subsequent dispatch in one transaction.
4. **Validation.** Reject mismatched session ownership or conversation with COMMON_4090, invalid participants with COMMON_4000 and non-owner stop requests with COMMON_4030.
5. **Cases.** A plain human message starts a single discussion. Only the expected agent advances it. A stopped or completed discussion stays terminal on late replies.
6. **Tests.** Phase1EndToEndSmokeIT exercises delayed sessions, concurrent creation, real IM messages, guard rejection, cancellation and versioned activation context.
7. **Pitfall.** Resolve the session before locking the verification record on both subscription and mention paths. Inverting that order deadlocks a concurrent replay. Lock session creation only on a miss and flush the MyBatis local cache before the second lookup.
