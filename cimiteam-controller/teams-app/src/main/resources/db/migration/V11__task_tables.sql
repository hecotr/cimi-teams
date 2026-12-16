-- Task, task dependency, and task activity tables aligned with
-- docs/architecture/java/phase1-db-schema.md §0.2 & §11.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

create extension if not exists pg_trgm;

-- 11.1 tk_task: Root tasks and subtasks (shared table)
create table tk_task (
  id                       varchar(64)  primary key,
  team_id                  varchar(64)  not null,
  team_session_id          varchar(64),
  root_id                  varchar(64)  not null,
  parent_id                varchar(64),
  depth                    int2         not null default 0,
  title                    varchar(256) not null,
  description              text,
  completion_criteria      text,
  status                   varchar(32)  not null,
  status_before_pause      varchar(32),
  paused                   boolean      not null default false,
  paused_at                timestamp,
  paused_reason            varchar(512),
  blocked_reason           varchar(512),
  cancel_reason            varchar(512),
  priority                 varchar(16)  not null default 'MEDIUM',
  creator_member_id        varchar(64)  not null,
  business_owner_member_id varchar(64),
  assignee_member_id       varchar(64),
  acceptor_member_id       varchar(64),
  acceptance_mode          varchar(16)  not null default 'SELF',
  due_at                   timestamp,
  started_at               timestamp,
  completed_at             timestamp,
  current_round            int4         not null default 1,
  conversation_id          varchar(64),
  workspace_id             varchar(64),
  source_conversation_id   varchar(64),
  source_message_ids       jsonb,
  archived                 boolean      not null default false,
  archived_at              timestamp,
  version                  int4         not null default 0,
  is_delete                int2         not null default 0,
  create_by                varchar(32)  not null,
  create_time              timestamp    not null default now(),
  update_by                varchar(32)  not null,
  update_time              timestamp    not null default now(),
  constraint ck_tk_task_root check (
    (parent_id is null and depth = 0 and root_id = id)
    or (parent_id is not null and depth > 0)
  )
);

create index idx_tk_task_team_status
  on tk_task (team_id, status)
  where is_delete = 0 and archived = false;

create index idx_tk_task_root
  on tk_task (root_id)
  where is_delete = 0;

create index idx_tk_task_parent
  on tk_task (parent_id)
  where parent_id is not null and is_delete = 0;

create index idx_tk_task_assignee_status
  on tk_task (assignee_member_id, status)
  where assignee_member_id is not null and is_delete = 0;

create index idx_tk_task_acceptor_status
  on tk_task (acceptor_member_id, status)
  where acceptor_member_id is not null and is_delete = 0;

create index idx_tk_task_owner_status
  on tk_task (business_owner_member_id, status)
  where business_owner_member_id is not null and is_delete = 0;

create index idx_tk_task_title_trgm
  on tk_task using gin (title gin_trgm_ops)
  where is_delete = 0;

-- 11.2 tk_task_dependency: Acyclic DAG dependencies within a task graph
create table tk_task_dependency (
  id                 varchar(64) primary key,
  root_id            varchar(64) not null,
  upstream_task_id   varchar(64) not null references tk_task (id),
  downstream_task_id varchar(64) not null references tk_task (id),
  is_delete          int2        not null default 0,
  create_by          varchar(32) not null,
  create_time        timestamp   not null default now(),
  update_by          varchar(32) not null,
  update_time        timestamp   not null default now(),
  constraint ck_tk_dep_not_self check (upstream_task_id <> downstream_task_id)
);

create unique index uk_tk_dep
  on tk_task_dependency (upstream_task_id, downstream_task_id)
  where is_delete = 0;

create index idx_tk_dep_root
  on tk_task_dependency (root_id)
  where is_delete = 0;

create index idx_tk_dep_downstream
  on tk_task_dependency (downstream_task_id)
  where is_delete = 0;

-- 11.3 tk_task_activity: Field-level task change log & activity history
create table tk_task_activity (
  id            varchar(64) primary key,
  task_id       varchar(64) not null references tk_task (id),
  root_id       varchar(64) not null,
  operation     varchar(32) not null,
  changes       jsonb       not null default '[]'::jsonb,
  actor_id      varchar(64),
  actor_type    varchar(16) not null,
  source        varchar(16) not null,
  activation_id varchar(64),
  is_delete     int2        not null default 0,
  create_by     varchar(32) not null,
  create_time   timestamp   not null default now(),
  update_by     varchar(32) not null,
  update_time   timestamp   not null default now()
);

create index idx_tk_activity_task_time
  on tk_task_activity (task_id, create_time desc)
  where is_delete = 0;

create index idx_tk_activity_root_time
  on tk_task_activity (root_id, create_time desc)
  where is_delete = 0;
