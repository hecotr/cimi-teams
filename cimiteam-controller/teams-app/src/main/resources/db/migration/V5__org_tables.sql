-- Organization module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §4.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.
-- Note (R30): org_team_version intentionally has NO status column; confirmed_at IS NOT NULL
-- indicates a confirmed immutable version snapshot.

-- 4.1 org_team: Teams
create table org_team (
  id                      varchar(64)  primary key,
  project_id              varchar(64)  not null,
  name                    varchar(64)  not null,
  description             text,
  icon                    varchar(256),
  status                  varchar(16)  not null,
  owner_user_id           varchar(64)  not null,
  current_version_id      varchar(64),
  collab_definition_id    varchar(64)  not null,
  default_conversation_id varchar(64),
  has_run                 boolean      not null default false,
  archived_at             timestamp,
  version                 int4         not null default 0,
  is_delete               int2         not null default 0,
  create_by               varchar(32)  not null,
  create_time             timestamp    not null default now(),
  update_by               varchar(32)  not null,
  update_time             timestamp    not null default now()
);

create unique index uk_org_team_project_name
  on org_team (project_id, name)
  where is_delete = 0;

create index idx_org_team_project_status
  on org_team (project_id, status)
  where is_delete = 0;

-- 4.2 org_team_member: Team members (HUMAN / AGENT)
create table org_team_member (
  id                  varchar(64) primary key,
  team_id             varchar(64) not null references org_team (id),
  member_type         varchar(16) not null,
  user_id             varchar(64),
  agent_definition_id varchar(64),
  display_name        varchar(64) not null,
  team_role           varchar(16) not null,
  is_leader           boolean     not null default false,
  responsibility      text,
  status              varchar(16) not null,
  joined_at           timestamp   not null,
  removed_at          timestamp,
  version             int4        not null default 0,
  is_delete           int2        not null default 0,
  create_by           varchar(32) not null,
  create_time         timestamp   not null default now(),
  update_by           varchar(32) not null,
  update_time         timestamp   not null default now(),
  constraint ck_member_type check (
    (member_type = 'HUMAN' and user_id is not null)
    or (member_type = 'AGENT' and agent_definition_id is not null)
  )
);

create unique index uk_team_member_user
  on org_team_member (team_id, user_id)
  where status in ('ACTIVE', 'PAUSED') and member_type = 'HUMAN' and is_delete = 0;

create unique index uk_team_member_name
  on org_team_member (team_id, display_name)
  where status in ('ACTIVE', 'PAUSED') and is_delete = 0;

create unique index uk_team_leader
  on org_team_member (team_id)
  where is_leader = true and status in ('ACTIVE', 'PAUSED') and is_delete = 0;

create index idx_org_team_member_team
  on org_team_member (team_id)
  where is_delete = 0;

create index idx_org_team_member_user
  on org_team_member (user_id)
  where user_id is not null and is_delete = 0;

-- 4.3 org_team_version: Immutable team configuration versions (no status column per R30)
create table org_team_version (
  id           varchar(64)  primary key,
  team_id      varchar(64)  not null references org_team (id),
  version_no   int4         not null,
  snapshot     jsonb        not null,
  remark       varchar(256),
  confirmed_by varchar(64)  not null,
  confirmed_at timestamp    not null,
  is_delete    int2         not null default 0,
  create_by    varchar(32)  not null,
  create_time  timestamp    not null default now(),
  update_by    varchar(32)  not null,
  update_time  timestamp    not null default now()
);

create unique index uk_team_version
  on org_team_version (team_id, version_no)
  where is_delete = 0;
