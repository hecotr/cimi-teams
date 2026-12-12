-- Session module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §7.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.
-- Rules:
--   R19: sess_member_session.consumed_seq only advances when Activation ends in SUCCEEDED / YIELDED.
--   R24: sess_member_session.credential_worker_id binds the issued MCP credential to the holder Worker ID.

-- 7.1 sess_team_session: Team collaboration sessions (DISCUSSION / TASK)
create table sess_team_session (
  id                           varchar(64) primary key,
  team_id                      varchar(64) not null,
  kind                         varchar(16) not null,
  team_version_id              varchar(64) not null,
  collab_definition_version_id varchar(64) not null,
  snapshot                     jsonb       not null default '{}'::jsonb,
  root_task_id                 varchar(64),
  conversation_id              varchar(64) not null,
  status                       varchar(16) not null,
  agent_turn_count             int4        not null default 0,
  closed_at                    timestamp,
  version                      int4        not null default 0,
  is_delete                    int2        not null default 0,
  create_by                    varchar(32) not null,
  create_time                  timestamp   not null default now(),
  update_by                    varchar(32) not null,
  update_time                  timestamp   not null default now()
);

create index idx_sess_team_session_team_kind_status
  on sess_team_session (team_id, kind, status)
  where is_delete = 0;

create unique index uk_sess_root_task
  on sess_team_session (root_task_id)
  where root_task_id is not null and is_delete = 0;

create index idx_sess_team_session_conversation
  on sess_team_session (conversation_id)
  where is_delete = 0;

-- 7.2 sess_member_session: Agent member sessions (mapped to provider ACP sessions)
create table sess_member_session (
  id                          varchar(64)  primary key,
  team_session_id             varchar(64)  not null references sess_team_session (id),
  team_member_id              varchar(64)  not null,
  agent_definition_version_id varchar(64)  not null,
  provider_code               varchar(32)  not null,
  provider_session_id         varchar(128),
  status                      varchar(16)  not null,
  paused_reason               varchar(256),
  mcp_credential_hash         varchar(128),
  credential_worker_id        varchar(128),
  credential_issued_at        timestamp,
  credential_expires_at       timestamp,
  credential_revoked_at       timestamp,
  consumed_seq                bigint       not null default 0,
  last_turn_at                timestamp,
  isolated_reason             varchar(256),
  version                     int4         not null default 0,
  is_delete                   int2         not null default 0,
  create_by                   varchar(32)  not null,
  create_time                 timestamp    not null default now(),
  update_by                   varchar(32)  not null,
  update_time                 timestamp    not null default now()
);

create unique index uk_member_session_active
  on sess_member_session (team_session_id, team_member_id)
  where status in ('ACTIVE', 'PAUSED') and is_delete = 0;

create unique index uk_member_session_credential
  on sess_member_session (mcp_credential_hash)
  where mcp_credential_hash is not null and is_delete = 0;

create index idx_sess_member_session_member
  on sess_member_session (team_member_id)
  where is_delete = 0;
