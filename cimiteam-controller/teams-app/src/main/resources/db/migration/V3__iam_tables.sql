-- IAM module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §2.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

create extension if not exists pg_trgm;

-- 2.1 iam_user: Platform user accounts synchronized from enterprise SSO / IAM
create table iam_user (
  id            varchar(64)  primary key,
  sso_subject   varchar(128) not null,
  username      varchar(64)  not null,
  display_name  varchar(64)  not null,
  email         varchar(128),
  mobile        varchar(32),
  avatar_url    varchar(512),
  department    varchar(128),
  status        varchar(16)  not null default 'ACTIVE',
  disabled_at   timestamp,
  last_login_at timestamp,
  synced_at     timestamp,
  version       int4         not null default 0,
  is_delete     int2         not null default 0,
  create_by     varchar(32)  not null,
  create_time   timestamp    not null default now(),
  update_by     varchar(32)  not null,
  update_time   timestamp    not null default now()
);

create unique index uk_iam_user_sso_subject
  on iam_user (sso_subject)
  where is_delete = 0;
create unique index uk_iam_user_username
  on iam_user (username)
  where is_delete = 0;
create index idx_iam_user_status
  on iam_user (status)
  where is_delete = 0;
create index idx_iam_user_name_trgm
  on iam_user using gin ((display_name || ' ' || username) gin_trgm_ops);

-- 2.2 iam_role: Platform roles
create table iam_role (
  id          varchar(64)  primary key,
  code        varchar(32)  not null,
  name        varchar(64)  not null,
  description varchar(256),
  builtin     boolean      not null default false,
  is_delete   int2         not null default 0,
  create_by   varchar(32)  not null,
  create_time timestamp    not null default now(),
  update_by   varchar(32)  not null,
  update_time timestamp    not null default now()
);

create unique index uk_iam_role_code
  on iam_role (code)
  where is_delete = 0;

-- 2.3 iam_role_permission: Permissions assigned to platform roles
create table iam_role_permission (
  id          varchar(64) primary key,
  role_code   varchar(32) not null,
  permission  varchar(64) not null,
  is_delete   int2        not null default 0,
  create_by   varchar(32) not null,
  create_time timestamp   not null default now(),
  update_by   varchar(32) not null,
  update_time timestamp   not null default now()
);

create unique index uk_iam_role_permission
  on iam_role_permission (role_code, permission)
  where is_delete = 0;

-- 2.4 iam_user_role: User to platform role assignments
create table iam_user_role (
  id          varchar(64) primary key,
  user_id     varchar(64) not null,
  role_code   varchar(32) not null,
  granted_by  varchar(64),
  is_delete   int2        not null default 0,
  create_by   varchar(32) not null,
  create_time timestamp   not null default now(),
  update_by   varchar(32) not null,
  update_time timestamp   not null default now()
);

create unique index uk_iam_user_role
  on iam_user_role (user_id, role_code)
  where is_delete = 0;
create index idx_iam_user_role_user_id
  on iam_user_role (user_id)
  where is_delete = 0;

-- 2.5 iam_refresh_token: Refresh tokens for SSO sessions
create table iam_refresh_token (
  id          varchar(64)  primary key,
  user_id     varchar(64)  not null,
  token_hash  varchar(128) not null,
  client_info varchar(256),
  expires_at  timestamp    not null,
  revoked_at  timestamp,
  is_delete   int2         not null default 0,
  create_by   varchar(32)  not null,
  create_time timestamp    not null default now(),
  update_by   varchar(32)  not null,
  update_time timestamp    not null default now()
);

create unique index uk_iam_refresh_token_hash
  on iam_refresh_token (token_hash)
  where is_delete = 0;
create index idx_iam_refresh_token_active_user
  on iam_refresh_token (user_id)
  where revoked_at is null and is_delete = 0;

-- Seed Phase 1 built-in roles (idempotent)
insert into iam_role (id, code, name, description, builtin, is_delete, create_by, update_by)
values
  ('00000000000000000000000000000101', 'SUPER_ADMIN',    '超级管理员', '全局配置、角色与权限点管理',             true, 0, 'system', 'system'),
  ('00000000000000000000000000000102', 'PLATFORM_ADMIN', '平台管理员', '用户、团队、Agent 定义、预算与系统管理',   true, 0, 'system', 'system'),
  ('00000000000000000000000000000103', 'ADMIN',          '管理员',     '用户、团队、Agent 定义、预算与审计管理',   true, 0, 'system', 'system'),
  ('00000000000000000000000000000104', 'AUDITOR',        '审计员',     '只读审计日志与运维观测权限',               true, 0, 'system', 'system'),
  ('00000000000000000000000000000105', 'USER',           '普通用户',   '基础登录与参与受邀团队协作',               true, 0, 'system', 'system')
on conflict (id) do nothing;

-- Seed built-in role permissions (idempotent)
insert into iam_role_permission (id, role_code, permission, is_delete, create_by, update_by)
values
  ('00000000000000000000000000000201', 'SUPER_ADMIN',    'admin:user:manage',  0, 'system', 'system'),
  ('00000000000000000000000000000202', 'SUPER_ADMIN',    'admin:agent:manage', 0, 'system', 'system'),
  ('00000000000000000000000000000203', 'SUPER_ADMIN',    'project:create',     0, 'system', 'system'),
  ('00000000000000000000000000000204', 'SUPER_ADMIN',    'audit:read',         0, 'system', 'system'),
  ('00000000000000000000000000000205', 'SUPER_ADMIN',    'ops:read',           0, 'system', 'system'),
  ('00000000000000000000000000000206', 'PLATFORM_ADMIN', 'admin:user:manage',  0, 'system', 'system'),
  ('00000000000000000000000000000207', 'PLATFORM_ADMIN', 'admin:agent:manage', 0, 'system', 'system'),
  ('00000000000000000000000000000208', 'PLATFORM_ADMIN', 'project:create',     0, 'system', 'system'),
  ('00000000000000000000000000000209', 'PLATFORM_ADMIN', 'audit:read',         0, 'system', 'system'),
  ('00000000000000000000000000000210', 'PLATFORM_ADMIN', 'ops:read',           0, 'system', 'system'),
  ('00000000000000000000000000000211', 'ADMIN',          'admin:user:manage',  0, 'system', 'system'),
  ('00000000000000000000000000000212', 'ADMIN',          'admin:agent:manage', 0, 'system', 'system'),
  ('00000000000000000000000000000213', 'ADMIN',          'project:create',     0, 'system', 'system'),
  ('00000000000000000000000000000214', 'ADMIN',          'audit:read',         0, 'system', 'system'),
  ('00000000000000000000000000000215', 'AUDITOR',        'audit:read',         0, 'system', 'system'),
  ('00000000000000000000000000000216', 'AUDITOR',        'ops:read',           0, 'system', 'system'),
  ('00000000000000000000000000000217', 'USER',           'project:create',     0, 'system', 'system')
on conflict (id) do nothing;
