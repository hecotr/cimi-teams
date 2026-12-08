# Database Guidelines

> Database conventions for the Java backend (`cimiteam-controller/`).

## Overview

PostgreSQL 16 is the system of record. Access goes through MyBatis-Plus. Flyway owns every DDL statement. Table design source: `docs/architecture/java/phase1-db-schema.md`.

## Migrations

- Scripts live in `teams-app/src/main/resources/db/migration` and follow the `V<n>__<snake_case>.sql` naming.
- `V1__platform_framework_tables.sql` holds the framework-owned tables only: `scheduled_tasks` (db-scheduler), `shedlock`, and `event_publication` (Spring Modulith JDBC, v2 schema). Copy framework DDL verbatim from the library's own schema file.
- Frameworks never create their own tables. Spring Modulith runs with `spring.modulith.events.jdbc.schema-initialization.enabled=false`.
- A module's tables arrive in the same change as the module's first use case. Platform capability tables (`outbox_event`, `inbox_record`, `idempotency_record`) arrive with their platform module.

## Common Fields and IDs

- Common fields per phase1-db-schema.md: `id varchar(64)`, `is_delete int2`, `create_by`, `create_time`, `update_by`, `update_time`.
- IDs are 32-char UUIDs without dashes (`mybatis-plus.global-config.db-config.id-type=assign_uuid`). Order and page by `create_time` or the per-conversation `seq`, never by `id`.
- Logical delete uses field `isDelete`, with 1 for deleted and 0 for live.

## Cross-Module Rule

Each module owns its tables. Never join across module tables and never use another module's mapper. Cross-module reads go through the `query` module's projections.
