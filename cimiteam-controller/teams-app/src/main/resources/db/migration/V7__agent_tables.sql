-- Agent module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §5.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

-- 5.1 agt_provider: Execution providers (OPENCODE_ACP, CIMI_HARNESS)
create table agt_provider (
  id           varchar(64) primary key,
  code         varchar(32) not null,
  name         varchar(64) not null,
  status       varchar(16) not null,
  capabilities jsonb       not null,
  config       jsonb,
  version      int4        not null default 0,
  is_delete    int2        not null default 0,
  create_by    varchar(32) not null,
  create_time  timestamp   not null default now(),
  update_by    varchar(32) not null,
  update_time  timestamp   not null default now()
);

create unique index uk_agt_provider_code
  on agt_provider (code)
  where is_delete = 0;

-- 5.2 agt_agent_definition: Whitelisted Agent definitions / profiles
create table agt_agent_definition (
  id                 varchar(64)  primary key,
  name               varchar(64)  not null,
  description        text,
  avatar_url         varchar(512),
  provider_code      varchar(32)  not null,
  status             varchar(16)  not null,
  current_version_no int4         not null,
  version            int4         not null default 0,
  is_delete          int2         not null default 0,
  create_by          varchar(32)  not null,
  create_time        timestamp    not null default now(),
  update_by          varchar(32)  not null,
  update_time        timestamp    not null default now()
);

create unique index uk_agt_agent_definition_name
  on agt_agent_definition (name)
  where is_delete = 0;

create index idx_agt_agent_definition_status
  on agt_agent_definition (status)
  where is_delete = 0;

-- 5.3 agt_agent_definition_version: Immutable Agent definition versions
create table agt_agent_definition_version (
  id                varchar(64)  primary key,
  definition_id     varchar(64)  not null references agt_agent_definition (id),
  version_no        int4         not null,
  model             varchar(128) not null,
  instructions      text         not null,
  tool_policy       jsonb        not null,
  extra_mcp_servers jsonb,
  limits            jsonb        not null,
  auto_post_output  boolean      not null default true,
  change_note       varchar(256),
  is_delete         int2         not null default 0,
  create_by         varchar(32)  not null,
  create_time       timestamp    not null default now(),
  update_by         varchar(32)  not null,
  update_time       timestamp    not null default now()
);

create unique index uk_agent_def_version
  on agt_agent_definition_version (definition_id, version_no)
  where is_delete = 0;

-- 5.4 agt_session_permission_rule: Session-scoped remembered permission rules
create table agt_session_permission_rule (
  id                varchar(64)  primary key,
  member_session_id varchar(64)  not null,
  tool_kind         varchar(64)  not null,
  pattern           varchar(512),
  decision          varchar(16)  not null,
  source_todo_id    varchar(64),
  revoked_at        timestamp,
  revoked_by        varchar(64),
  is_delete         int2         not null default 0,
  create_by         varchar(32)  not null,
  create_time       timestamp    not null default now(),
  update_by         varchar(32)  not null,
  update_time       timestamp    not null default now()
);

create index idx_agt_session_perm_rule_active
  on agt_session_permission_rule (member_session_id)
  where revoked_at is null and is_delete = 0;

-- 5.5 agt_permission_decision: Tool permission evaluation & decision records (R21: pattern_hint + VOIDED)
create table agt_permission_decision (
  id                varchar(64)  primary key,
  activation_id     varchar(64)  not null,
  member_session_id varchar(64)  not null,
  tool_call_id      varchar(128) not null,
  tool_kind         varchar(64)  not null,
  tool_title        varchar(256),
  args_digest       text,
  pattern_hint      varchar(512),
  decision          varchar(16),
  source            varchar(16)  not null,
  todo_id           varchar(64),
  decided_by        varchar(64),
  requested_at      timestamp    not null,
  decided_at        timestamp,
  is_delete         int2         not null default 0,
  create_by         varchar(32)  not null,
  create_time       timestamp    not null default now(),
  update_by         varchar(32)  not null,
  update_time       timestamp    not null default now()
);

create unique index uk_perm_decision
  on agt_permission_decision (activation_id, tool_call_id)
  where is_delete = 0;

create index idx_agt_perm_decision_todo
  on agt_permission_decision (todo_id)
  where todo_id is not null and is_delete = 0;

create index idx_agt_perm_decision_activation_pending
  on agt_permission_decision (activation_id)
  where decision is null and is_delete = 0;

-- Seed Phase 1 execution providers (idempotent)
insert into agt_provider (
  id, code, name, status, capabilities, config, version, is_delete, create_by, update_by
) values (
  '00000000000000000000000000000701',
  'OPENCODE_ACP',
  'OpenCode ACP 执行提供方',
  'ACTIVE',
  '{"loadSession":true,"streaming":true,"cancel":true,"permissionRequest":true,"mcpHttp":true}'::jsonb,
  '{"idleReclaimSeconds":600}'::jsonb,
  0,
  0,
  'system',
  'system'
), (
  '00000000000000000000000000000702',
  'CIMI_HARNESS',
  'Cimi Harness 执行提供方（预留）',
  'DISABLED',
  '{"loadSession":true,"streaming":true,"cancel":true,"permissionRequest":true,"mcpHttp":true}'::jsonb,
  '{"idleReclaimSeconds":300}'::jsonb,
  0,
  0,
  'system',
  'system'
) on conflict (id) do nothing;
