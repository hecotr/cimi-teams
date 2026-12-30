-- Supporting modules tables: context, event, budget, audit.
-- Aligned with docs/architecture/java/phase1-db-schema.md §0.2, §14, §15.1, §15.3 (R7), §16.2.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.
-- Phase 1 uses standard tables with complete indexes so Flyway migrations and tests can insert
-- records for any timestamp without manual monthly partition pre-creation.

-- =============================================================================
-- 14. Context module: ctx_summary & ctx_item (CX-001 ~ CX-003)
-- =============================================================================

-- 14.1 ctx_summary: Conversation segmented summaries (CX-002)
create table ctx_summary (
  id              varchar(64)  primary key,
  conversation_id varchar(64)  not null,
  from_seq        bigint       not null,
  to_seq          bigint       not null,
  summary         text         not null,
  model           varchar(128),
  superseded      boolean      not null default false,
  is_delete       int2         not null default 0,
  create_by       varchar(32)  not null,
  create_time     timestamp    not null default now(),
  update_by       varchar(32)  not null,
  update_time     timestamp    not null default now()
);

create index idx_ctx_summary_conv_to_seq
  on ctx_summary (conversation_id, to_seq desc)
  where superseded = false and is_delete = 0;

-- 14.2 ctx_item: Scoped shared context items (CX-001, CX-005, CX-007)
create table ctx_item (
  id          varchar(64)  primary key,
  scope_type  varchar(32)  not null,
  scope_id    varchar(64)  not null,
  item_type   varchar(32)  not null,
  title       varchar(256) not null,
  content     text         not null,
  ref_type    varchar(32),
  ref_id      varchar(64),
  version     int4         not null default 1,
  is_delete   int2         not null default 0,
  create_by   varchar(32)  not null,
  create_time timestamp    not null default now(),
  update_by   varchar(32)  not null,
  update_time timestamp    not null default now()
);

create index idx_ctx_item_scope_time
  on ctx_item (scope_type, scope_id, create_time desc)
  where is_delete = 0;

create index idx_ctx_item_scope_type_time
  on ctx_item (scope_type, scope_id, item_type, create_time desc)
  where is_delete = 0;

-- =============================================================================
-- 15.1 Event module: ev_event_store (EV-002)
-- =============================================================================

create table ev_event_store (
  id                varchar(64) primary key,
  type              varchar(64) not null,
  schema_version    smallint    not null default 1,
  aggregate_type    varchar(32) not null,
  aggregate_id      varchar(64) not null,
  aggregate_version int4,
  team_id           varchar(64),
  team_session_id   varchar(64),
  task_id           varchar(64),
  actor_id          varchar(64),
  actor_type        varchar(16),
  payload           jsonb       not null default '{}'::jsonb,
  causation_id      varchar(64),
  correlation_id    varchar(64),
  trace_id          varchar(64),
  is_delete         int2        not null default 0,
  create_by         varchar(32) not null,
  create_time       timestamp   not null default now(),
  update_by         varchar(32) not null,
  update_time       timestamp   not null default now()
);

create index idx_ev_event_store_team_type_time
  on ev_event_store (team_id, type, create_time desc)
  where is_delete = 0;

create index idx_ev_event_store_task_time
  on ev_event_store (task_id, create_time desc)
  where task_id is not null and is_delete = 0;

create index idx_ev_event_store_session_time
  on ev_event_store (team_session_id, create_time desc)
  where team_session_id is not null and is_delete = 0;

create index idx_ev_event_store_agg_time
  on ev_event_store (aggregate_type, aggregate_id, create_time)
  where is_delete = 0;

-- =============================================================================
-- 15.3 Budget module: bg_usage_ledger (BG-003, BG-004, BG-007, R7)
-- =============================================================================

create table bg_usage_ledger (
  id              varchar(64)  primary key,
  team_id         varchar(64)  not null,
  team_session_id varchar(64),
  task_id         varchar(64),
  root_task_id    varchar(64),
  team_member_id  varchar(64),
  activation_id   varchar(64),
  kind            varchar(16)  not null,
  model           varchar(128),
  input_tokens    bigint       not null default 0,
  output_tokens   bigint       not null default 0,
  duration_ms     bigint,
  active_exec_ms  bigint,
  is_delete       int2         not null default 0,
  create_by       varchar(32)  not null,
  create_time     timestamp    not null default now(),
  update_by       varchar(32)  not null,
  update_time     timestamp    not null default now()
);

create index idx_bg_usage_root_task_time
  on bg_usage_ledger (root_task_id, create_time)
  where root_task_id is not null and is_delete = 0;

create index idx_bg_usage_team_time
  on bg_usage_ledger (team_id, create_time)
  where is_delete = 0;

-- R7: Demoted from unique index uk_usage_activation to regular index idx_usage_activation;
-- deduplication is enforced via CompleteTurn CAS on mb_activation.
create index idx_usage_activation
  on bg_usage_ledger (activation_id, kind, create_time)
  where activation_id is not null and is_delete = 0;

-- =============================================================================
-- 16.2 Audit module: aud_audit_log (AD-009)
-- =============================================================================

create table aud_audit_log (
  id            varchar(64)   primary key,
  actor_id      varchar(64),
  actor_type    varchar(16)   not null,
  actor_name    varchar(64),
  action        varchar(64)   not null,
  resource_type varchar(32)   not null,
  resource_id   varchar(64),
  team_id       varchar(64),
  summary       varchar(1024),
  client_ip     varchar(64),
  source        varchar(16)   not null,
  trace_id      varchar(64),
  result        varchar(16)   not null,
  is_delete     int2          not null default 0,
  create_by     varchar(32)   not null,
  create_time   timestamp     not null default now(),
  update_by     varchar(32)   not null,
  update_time   timestamp     not null default now()
);

create index idx_aud_audit_log_actor_time
  on aud_audit_log (actor_id, create_time desc)
  where actor_id is not null and is_delete = 0;

create index idx_aud_audit_log_resource_time
  on aud_audit_log (resource_type, resource_id, create_time desc)
  where is_delete = 0;

create index idx_aud_audit_log_action_time
  on aud_audit_log (action, create_time desc)
  where is_delete = 0;

create index idx_aud_audit_log_team_time
  on aud_audit_log (team_id, create_time desc)
  where team_id is not null and is_delete = 0;
