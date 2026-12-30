-- Collaboration definition module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §6.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

-- 6.1 def_collab_definition: Collaboration definitions (Phase 1 ships built-in default only)
create table def_collab_definition (
  id                 varchar(64) primary key,
  name               varchar(64) not null,
  description        text,
  builtin            boolean     not null default false,
  current_version_no int         not null default 1,
  status             varchar(16) not null default 'ACTIVE',
  version            int4        not null default 0,
  is_delete          int2        not null default 0,
  create_by          varchar(32) not null,
  create_time        timestamp   not null default now(),
  update_by          varchar(32) not null,
  update_time        timestamp   not null default now()
);

create unique index uk_def_collab_definition_name
  on def_collab_definition (name)
  where is_delete = 0;

create index idx_def_collab_definition_status
  on def_collab_definition (status)
  where is_delete = 0;

create index idx_def_collab_definition_builtin
  on def_collab_definition (builtin)
  where is_delete = 0;

-- 6.2 def_collab_definition_version: Immutable collaboration definition versions
create table def_collab_definition_version (
  id              varchar(64) primary key,
  definition_id   varchar(64) not null references def_collab_definition (id),
  version_no      int         not null,
  mode            varchar(32) not null,
  instructions    text,
  response_policy jsonb       not null,
  guard_policy    jsonb       not null,
  autonomy_policy jsonb       not null,
  is_delete       int2        not null default 0,
  create_by       varchar(32) not null,
  create_time     timestamp   not null default now(),
  update_by       varchar(32) not null,
  update_time     timestamp   not null default now()
);

create unique index uk_def_version
  on def_collab_definition_version (definition_id, version_no)
  where is_delete = 0;

-- Seed Phase 1 built-in default collaboration definition (idempotent)
insert into def_collab_definition (
  id, name, description, builtin, current_version_no, status, version, is_delete, create_by, update_by
)
values (
  '00000000000000000000000000000601',
  '默认协作定义（Leader 中心化）',
  '一期内置默认协作定义：Leader 中心化协作 + 显式 @ 触发 + 防循环 Guard 保护',
  true,
  1,
  'ACTIVE',
  0,
  0,
  'system',
  'system'
)
on conflict (id) do nothing;

insert into def_collab_definition_version (
  id, definition_id, version_no, mode, instructions, response_policy, guard_policy, autonomy_policy,
  is_delete, create_by, update_by
)
values (
  '00000000000000000000000000000602',
  '00000000000000000000000000000601',
  1,
  'LEADER_CENTRALIZED',
  '默认采用 Leader 中心化协作模式：真人消息未显式 @ 时由 Leader 默认响应，显式 @ 成员必然唤醒，严格遵守防循环与并发限制。',
  '{
    "mode": "CONSERVATIVE",
    "defaultResponseMode": "LEADER_MANAGED",
    "explicitMentionEnabled": true,
    "leaderDefaultForHumanEnabled": true,
    "fastAskDegradedToNormal": true,
    "humanChatSilent": true,
    "debounceWindowMs": 2000,
    "agentMayInitiate": false,
    "allHumansWakesAgents": false
  }'::jsonb,
  '{
    "maxChainDepth": 6,
    "maxPingPongTurns": 4,
    "pingPongWindowSeconds": 600,
    "maxConcurrentTurnsPerTeam": 4,
    "debounceWindowMs": 2000
  }'::jsonb,
  '{
    "createSubtask": ["LEADER", "ADMIN", "OWNER", "HUMAN_MEMBER"],
    "assignTask": ["LEADER", "ADMIN", "OWNER"],
    "claimTask": ["ANY_MEMBER"],
    "editDependency": ["LEADER", "ADMIN", "OWNER"]
  }'::jsonb,
  0,
  'system',
  'system'
)
on conflict (id) do nothing;
