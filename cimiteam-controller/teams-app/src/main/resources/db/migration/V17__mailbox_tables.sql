-- Mailbox & Activation module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §10.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.
-- Rules:
--   R6:  draft_id & attempt correlate streaming drafts with final messages.
--   R7:  CompleteTurn uses non-terminal CAS on mb_activation; active_exec_ms & wait_duration_ms separated.
--   R16: ClaimBatch requires status='READY' AND available_at <= now() ordered by (priority, create_time).
--   R18: mb_lease fencing_token increments on claim, release, ack, and reconcile takeover.
--   R19: Activation supports YIELDED status; consumed_seq only advances on SUCCEEDED / YIELDED.
--   R20: ReportAlive drives reconciliation for in-flight activations and expired leases.
--   R25: chain_depth recorded on both mb_mailbox_item and mb_activation.
--   R27: Cancel/pause cascades cancellation of READY items with chain_depth > 0 in the same transaction.

-- 10.1 mb_mailbox_item: Agent pending work items
create table mb_mailbox_item (
  id                varchar(64)  primary key,
  member_session_id varchar(64)  not null,
  team_member_id    varchar(64)  not null,
  team_session_id   varchar(64)  not null,
  trigger_type      varchar(32)  not null,
  trigger_ref_type  varchar(16)  not null,
  trigger_ref_id    varchar(64)  not null,
  task_id           varchar(64),
  priority          smallint     not null default 5,
  dedup_key         varchar(256) not null,
  mergeable         boolean      not null default true,
  causation_id      varchar(64),
  chain_depth       int4         not null default 0,
  status            varchar(16)  not null,
  activation_id     varchar(64),
  attempt           int4         not null default 0,
  available_at      timestamp    not null default now(),
  result_note       varchar(512),
  version           int4         not null default 0,
  is_delete         int2         not null default 0,
  create_by         varchar(32)  not null,
  create_time       timestamp    not null default now(),
  update_by         varchar(32)  not null,
  update_time       timestamp    not null default now()
);

create unique index uk_mb_mailbox_item_dedup
  on mb_mailbox_item (dedup_key)
  where is_delete = 0;

create index idx_mb_ready
  on mb_mailbox_item (member_session_id, priority, create_time)
  where status = 'READY' and is_delete = 0;

create index idx_mb_trigger_ref
  on mb_mailbox_item (trigger_ref_type, trigger_ref_id)
  where is_delete = 0;

create index idx_mb_team_session_ready
  on mb_mailbox_item (team_session_id, chain_depth)
  where status = 'READY' and is_delete = 0;

-- 10.2 mb_lease: Per-member-session exclusive lease with fencing token
create table mb_lease (
  id                varchar(64)  primary key,
  member_session_id varchar(64)  not null,
  fencing_token     bigint       not null default 0,
  holder_worker_id  varchar(128),
  activation_id     varchar(64),
  expires_at        timestamp,
  is_delete         int2         not null default 0,
  create_by         varchar(32)  not null,
  create_time       timestamp    not null default now(),
  update_by         varchar(32)  not null,
  update_time       timestamp    not null default now()
);

create unique index uk_mb_lease_member_session
  on mb_lease (member_session_id)
  where is_delete = 0;

create index idx_mb_lease_holder_worker
  on mb_lease (holder_worker_id)
  where holder_worker_id is not null and is_delete = 0;

create index idx_mb_lease_expires_at
  on mb_lease (expires_at)
  where holder_worker_id is not null and is_delete = 0;

-- 10.3 mb_activation: Activation execution projection (Worker is authoritative; Java holds projection)
create table mb_activation (
  id                  varchar(64)   primary key,
  request_id          varchar(128)  not null,
  member_session_id   varchar(64)   not null,
  team_member_id      varchar(64)   not null,
  team_session_id     varchar(64)   not null,
  team_id             varchar(64)   not null,
  task_id             varchar(64),
  provider_code       varchar(32)   not null,
  provider_session_id varchar(128),
  fencing_token       bigint        not null,
  worker_id           varchar(128)  not null,
  status              varchar(16)   not null,
  chain_depth         int4          not null default 0,
  draft_id            varchar(64),
  attempt             int4          not null default 1,
  stop_reason         varchar(32),
  yield_kind          varchar(32)   not null default 'NONE',
  retryable           boolean,
  error_code          varchar(64),
  error_message       varchar(1024),
  final_message_id    varchar(64),
  input_tokens        bigint,
  output_tokens       bigint,
  active_exec_ms      bigint,
  wait_duration_ms    bigint        not null default 0,
  claimed_at          timestamp     not null default now(),
  started_at          timestamp,
  ended_at            timestamp,
  status_seq          int4          not null default 0,
  is_delete           int2          not null default 0,
  create_by           varchar(32)   not null,
  create_time         timestamp     not null default now(),
  update_by           varchar(32)   not null,
  update_time         timestamp     not null default now()
);

create unique index uk_mb_activation_request_id
  on mb_activation (request_id)
  where is_delete = 0;

create index idx_mb_activation_member_session
  on mb_activation (member_session_id, claimed_at desc)
  where is_delete = 0;

create index idx_mb_activation_task
  on mb_activation (task_id, claimed_at desc)
  where task_id is not null and is_delete = 0;

create index idx_mb_activation_team
  on mb_activation (team_id, claimed_at desc)
  where is_delete = 0;

create index idx_mb_activation_in_flight
  on mb_activation (status)
  where status in ('CLAIMED', 'SUBMITTED', 'RUNNING', 'UNKNOWN') and is_delete = 0;

-- 10.4 mb_activation_item: Batch mapping between Activation and Mailbox items
create table mb_activation_item (
  id              varchar(64) primary key,
  activation_id   varchar(64) not null references mb_activation (id),
  mailbox_item_id varchar(64) not null references mb_mailbox_item (id),
  ack_status      varchar(16),
  acked_at        timestamp,
  is_delete       int2        not null default 0,
  create_by       varchar(32) not null,
  create_time     timestamp   not null default now(),
  update_by       varchar(32) not null,
  update_time     timestamp   not null default now()
);

create unique index uk_mb_activation_item
  on mb_activation_item (activation_id, mailbox_item_id)
  where is_delete = 0;
