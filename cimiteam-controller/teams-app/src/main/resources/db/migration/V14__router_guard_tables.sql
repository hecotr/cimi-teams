-- Router & Guard module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §9.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.
-- Rules:
--   R25: chain_depth tracked across wakeups and enforced by Guard.
--   R26: LEADER_DEFAULT routing rule only matches sender_type = 'HUMAN'.
--   R27: Task PAUSED/CANCELLED rejects chained wakeups (chain_depth > 0) and records gd_guard_event.
--   R28: FAST_ASK degrades to NORMAL with rule_code = 'FAST_ASK_DEGRADED'; ASSISTANT/FAST_PATH always NONE.

-- 9.1 rt_route_decision: Deterministic message routing decisions
create table rt_route_decision (
  id               varchar(64)  primary key,
  message_id       varchar(64)  not null,
  conversation_id  varchar(64)  not null,
  team_session_id  varchar(64)  not null,
  path             varchar(16)  not null,
  targets          jsonb        not null default '[]'::jsonb,
  rule_code        varchar(64),
  rule_version     varchar(32),
  reason           varchar(512),
  blocked_by_guard boolean      not null default false,
  is_delete        int2         not null default 0,
  create_by        varchar(32)  not null,
  create_time      timestamp    not null default now(),
  update_by        varchar(32)  not null,
  update_time      timestamp    not null default now()
);

create unique index uk_rt_route_decision_message
  on rt_route_decision (message_id)
  where is_delete = 0;

create index idx_rt_route_decision_conv_time
  on rt_route_decision (conversation_id, create_time desc)
  where is_delete = 0;

create index idx_rt_route_decision_session_time
  on rt_route_decision (team_session_id, create_time desc)
  where is_delete = 0;

-- 9.2 gd_guard_event: Guard interception and anti-loop violation records
create table gd_guard_event (
  id              varchar(64) primary key,
  team_id         varchar(64) not null,
  team_session_id varchar(64) not null,
  rule            varchar(32) not null,
  action          varchar(16) not null,
  subject         jsonb       not null default '{}'::jsonb,
  todo_id         varchar(64),
  resolved        boolean     not null default false,
  is_delete       int2        not null default 0,
  create_by       varchar(32) not null,
  create_time     timestamp   not null default now(),
  update_by       varchar(32) not null,
  update_time     timestamp   not null default now()
);

create index idx_gd_guard_event_session_time
  on gd_guard_event (team_session_id, create_time desc)
  where is_delete = 0;

create index idx_gd_guard_event_team_time
  on gd_guard_event (team_id, create_time desc)
  where is_delete = 0;
