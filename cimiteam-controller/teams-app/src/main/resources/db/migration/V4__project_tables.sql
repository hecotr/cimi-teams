-- Project module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §3.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

-- 3.1 prj_project: Projects
create table prj_project (
  id            varchar(64)  primary key,
  code          varchar(32)  not null,
  name          varchar(128) not null,
  description   text,
  owner_user_id varchar(64)  not null,
  status        varchar(16)  not null,
  archived_at   timestamp,
  external_ref  varchar(128),
  version       int4         not null default 0,
  is_delete     int2         not null default 0,
  create_by     varchar(32)  not null,
  create_time   timestamp    not null default now(),
  update_by     varchar(32)  not null,
  update_time   timestamp    not null default now()
);

create unique index uk_prj_project_code
  on prj_project (code)
  where is_delete = 0;

create index idx_prj_project_status
  on prj_project (status)
  where is_delete = 0;

create index idx_prj_project_owner
  on prj_project (owner_user_id)
  where is_delete = 0;

-- 3.2 prj_project_member: Project members
create table prj_project_member (
  id          varchar(64) primary key,
  project_id  varchar(64) not null references prj_project (id),
  user_id     varchar(64) not null,
  role        varchar(16) not null,
  joined_at   timestamp   not null,
  is_delete   int2        not null default 0,
  create_by   varchar(32) not null,
  create_time timestamp   not null default now(),
  update_by   varchar(32) not null,
  update_time timestamp   not null default now()
);

create unique index uk_prj_project_member
  on prj_project_member (project_id, user_id)
  where is_delete = 0;

create index idx_prj_project_member_user
  on prj_project_member (user_id)
  where is_delete = 0;
