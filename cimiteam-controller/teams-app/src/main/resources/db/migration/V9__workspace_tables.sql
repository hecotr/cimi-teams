-- Workspace, file metadata, file lock, and artifact tables aligned with
-- docs/architecture/java/phase1-db-schema.md §0.2 & §13.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.
-- Note (R30): ws_artifact_version.status transitions strictly from PUBLISHED to ACCEPTED or REJECTED.

-- 13.2 ws_workspace: Team & Task Workspaces
create table ws_workspace (
  id          varchar(64)  primary key,
  type        varchar(16)  not null,
  team_id     varchar(64)  not null,
  task_id     varchar(64),
  root_path   varchar(512) not null,
  status      varchar(16)  not null,
  archived_at timestamp,
  is_delete   int2         not null default 0,
  create_by   varchar(32)  not null,
  create_time timestamp    not null default now(),
  update_by   varchar(32)  not null,
  update_time timestamp    not null default now(),
  constraint ck_ws_workspace_type check (
    (type = 'TEAM' and task_id is null)
    or (type = 'TASK' and task_id is not null)
  )
);

create unique index uk_ws_team
  on ws_workspace (team_id)
  where type = 'TEAM' and is_delete = 0;

create unique index uk_ws_task
  on ws_workspace (task_id)
  where task_id is not null and is_delete = 0;

create index idx_ws_workspace_team_status
  on ws_workspace (team_id, status)
  where is_delete = 0;

-- 13.1 / 13.2 ws_file: File metadata & Workspace tree entries (referencing external file service)
create table ws_file (
  id              varchar(64)   primary key,
  workspace_id    varchar(64)   references ws_workspace (id),
  rel_path        varchar(1024),
  is_dir          boolean       not null default false,
  file_service_id varchar(128)  not null,
  name            varchar(256)  not null,
  size_bytes      bigint        not null default 0,
  mime_type       varchar(128),
  sha256          varchar(64),
  scope_type      varchar(16)   not null,
  scope_id        varchar(64)   not null,
  status          varchar(16)   not null,
  is_delete       int2          not null default 0,
  create_by       varchar(32)   not null,
  create_time     timestamp     not null default now(),
  update_by       varchar(32)   not null,
  update_time     timestamp     not null default now()
);

create unique index uk_ws_file_service_id
  on ws_file (file_service_id)
  where is_delete = 0;

create unique index uk_ws_file_workspace_path
  on ws_file (workspace_id, rel_path)
  where workspace_id is not null and rel_path is not null and is_delete = 0;

create index idx_ws_file_scope
  on ws_file (scope_type, scope_id)
  where is_delete = 0;

create index idx_ws_file_workspace
  on ws_file (workspace_id)
  where workspace_id is not null and is_delete = 0;

-- 13.4 ws_file_lock: Cooperative file lease locks with fencing tokens
create table ws_file_lock (
  id               varchar(64)   primary key,
  workspace_id     varchar(64)   not null references ws_workspace (id),
  rel_path         varchar(1024) not null,
  holder_member_id varchar(64)   not null,
  activation_id    varchar(64),
  fencing_token    bigint        not null,
  expires_at       timestamp     not null,
  status           varchar(16)   not null,
  released_at      timestamp,
  released_by      varchar(64),
  is_delete        int2          not null default 0,
  create_by        varchar(32)   not null,
  create_time      timestamp     not null default now(),
  update_by        varchar(32)   not null,
  update_time      timestamp     not null default now()
);

create unique index uk_file_lock_held
  on ws_file_lock (workspace_id, rel_path)
  where status = 'HELD' and is_delete = 0;

create index idx_ws_file_lock_workspace_status
  on ws_file_lock (workspace_id, status)
  where is_delete = 0;

-- 13.5 ws_artifact: Task artifacts
create table ws_artifact (
  id                   varchar(64)  primary key,
  team_id              varchar(64)  not null,
  task_id              varchar(64)  not null,
  root_task_id         varchar(64)  not null,
  name                 varchar(256) not null,
  description          text,
  visibility           varchar(16)  not null,
  latest_version_no    int4         not null default 0,
  created_by_member_id varchar(64)  not null,
  version              int4         not null default 0,
  is_delete            int2         not null default 0,
  create_by            varchar(32)  not null,
  create_time          timestamp    not null default now(),
  update_by            varchar(32)  not null,
  update_time          timestamp    not null default now()
);

create index idx_ws_artifact_task
  on ws_artifact (task_id)
  where is_delete = 0;

create index idx_ws_artifact_root_task
  on ws_artifact (root_task_id)
  where is_delete = 0;

create unique index uk_artifact_name
  on ws_artifact (task_id, name)
  where is_delete = 0;

-- 13.6 ws_artifact_version: Immutable artifact versions (status: PUBLISHED -> ACCEPTED / REJECTED)
create table ws_artifact_version (
  id                     varchar(64)   primary key,
  artifact_id            varchar(64)   not null references ws_artifact (id),
  version_no             int4          not null,
  source_path            varchar(1024),
  file_service_id        varchar(128)  not null,
  content_hash           varchar(64)   not null,
  size_bytes             bigint        not null,
  mime_type              varchar(128),
  note                   text,
  status                 varchar(16)   not null,
  published_by_member_id varchar(64)   not null,
  activation_id          varchar(64),
  idempotency_key        varchar(128),
  is_delete              int2          not null default 0,
  create_by              varchar(32)   not null,
  create_time            timestamp     not null default now(),
  update_by              varchar(32)   not null,
  update_time            timestamp     not null default now()
);

create unique index uk_artifact_version
  on ws_artifact_version (artifact_id, version_no)
  where is_delete = 0;

create unique index uk_artifact_publish_idem
  on ws_artifact_version (artifact_id, idempotency_key)
  where idempotency_key is not null and is_delete = 0;
