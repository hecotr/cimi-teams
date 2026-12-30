-- IM module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §8.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.
-- Phase 1 uses standard tables with complete indexes so Flyway migrations and tests can insert
-- messages for any timestamp without manual monthly partition pre-creation.

create extension if not exists pg_trgm;

-- 8.1 im_conversation: Conversations (TEAM_CHANNEL / TASK_THREAD)
create table im_conversation (
  id                   varchar(64)  primary key,
  team_id              varchar(64)  not null,
  team_session_id      varchar(64)  not null,
  type                 varchar(16)  not null,
  name                 varchar(128) not null,
  description          varchar(512),
  is_default           boolean      not null default false,
  status               varchar(16)  not null,
  response_mode        varchar(24)  not null default 'LEADER_MANAGED',
  agents_can_read      boolean      not null default true,
  history_visibility   varchar(16)  not null,
  last_seq             bigint       not null default 0,
  last_message_id      varchar(64),
  last_message_at      timestamp,
  last_message_preview varchar(256),
  archived_at          timestamp,
  version              int4         not null default 0,
  is_delete            int2         not null default 0,
  create_by            varchar(32)  not null,
  create_time          timestamp    not null default now(),
  update_by            varchar(32)  not null,
  update_time          timestamp    not null default now()
);

create index idx_im_conv_team_status
  on im_conversation (team_id, status)
  where is_delete = 0;

create unique index uk_conv_team_default
  on im_conversation (team_id)
  where is_default = true and is_delete = 0;

-- 8.2 im_conversation_member: Conversation members (HUMAN / AGENT)
create table im_conversation_member (
  id              varchar(64) primary key,
  conversation_id varchar(64) not null references im_conversation (id),
  team_member_id  varchar(64) not null,
  member_type     varchar(16) not null,
  user_id         varchar(64),
  status          varchar(16) not null,
  joined_at       timestamp   not null,
  joined_seq      bigint      not null default 0,
  removed_at      timestamp,
  pinned          boolean     not null default false,
  muted           boolean     not null default false,
  is_delete       int2        not null default 0,
  create_by       varchar(32) not null,
  create_time     timestamp   not null default now(),
  update_by       varchar(32) not null,
  update_time     timestamp   not null default now()
);

create unique index uk_im_conv_member
  on im_conversation_member (conversation_id, team_member_id)
  where is_delete = 0;

create index idx_im_conv_member_user_status
  on im_conversation_member (user_id, status)
  where user_id is not null and is_delete = 0;

-- 8.3 im_message: Messages (includes R4 tombstone, R10 agent_readable, R28 ASSISTANT/FAST_PATH)
create table im_message (
  id                  varchar(64) primary key,
  conversation_id     varchar(64) not null references im_conversation (id),
  seq                 bigint      not null,
  sender_member_id    varchar(64),
  sender_type         varchar(16) not null,
  type                varchar(16) not null,
  interaction_mode    varchar(16) not null default 'NORMAL',
  visibility_scope    varchar(16) not null default 'CONVERSATION',
  agent_readable      boolean     not null default true,
  classifications     jsonb       not null default '[]'::jsonb,
  context_refs        jsonb,
  content             jsonb       not null,
  content_text        text,
  reply_to_message_id varchar(64),
  causation_type      varchar(16),
  causation_id        varchar(64),
  chain_depth         int4        not null default 0,
  activation_id       varchar(64),
  draft_id            varchar(64),
  attempt             int4,
  interrupted         boolean     not null default false,
  status              varchar(16) not null default 'NORMAL',
  recalled_at         timestamp,
  recalled_by         varchar(64),
  is_delete           int2        not null default 0,
  create_by           varchar(32) not null,
  create_time         timestamp   not null default now(),
  update_by           varchar(32) not null,
  update_time         timestamp   not null default now()
);

create unique index uk_msg_conv_seq
  on im_message (conversation_id, seq)
  where is_delete = 0;

create index idx_msg_activation
  on im_message (activation_id)
  where activation_id is not null and is_delete = 0;

create index idx_msg_text_trgm
  on im_message using gin (content_text gin_trgm_ops)
  where content_text is not null and is_delete = 0;

-- 8.4 im_message_send_dedup: Send idempotency (R3 COMMON_4092 cross-conversation conflict)
create table im_message_send_dedup (
  id               varchar(64) primary key,
  sender_member_id varchar(64) not null,
  client_msg_id    varchar(64) not null,
  message_id       varchar(64) not null,
  seq              bigint      not null,
  conversation_id  varchar(64) not null,
  is_delete        int2        not null default 0,
  create_by        varchar(32) not null,
  create_time      timestamp   not null default now(),
  update_by        varchar(32) not null,
  update_time      timestamp   not null default now()
);

create unique index uk_msg_send_dedup
  on im_message_send_dedup (sender_member_id, client_msg_id)
  where is_delete = 0;

-- 8.5 im_message_mention: Structured @ mentions (R8 seq column & composite index)
create table im_message_mention (
  id               varchar(64) primary key,
  message_id       varchar(64) not null,
  conversation_id  varchar(64) not null,
  seq              bigint      not null,
  target_type      varchar(16) not null,
  target_member_id varchar(64),
  target_user_id   varchar(64),
  is_delete        int2        not null default 0,
  create_by        varchar(32) not null,
  create_time      timestamp   not null default now(),
  update_by        varchar(32) not null,
  update_time      timestamp   not null default now()
);

create index idx_mention_target_user
  on im_message_mention (target_user_id, create_time desc)
  where target_user_id is not null and is_delete = 0;

create index idx_mention_message
  on im_message_mention (message_id)
  where is_delete = 0;

create index idx_mention_conv_target_seq
  on im_message_mention (conversation_id, target_member_id, seq)
  where is_delete = 0;

-- 8.6 im_read_cursor: Per-member read cursor (R9)
create table im_read_cursor (
  id              varchar(64) primary key,
  conversation_id varchar(64) not null references im_conversation (id),
  team_member_id  varchar(64) not null,
  last_read_seq   bigint      not null default 0,
  last_read_at    timestamp,
  is_delete       int2        not null default 0,
  create_by       varchar(32) not null,
  create_time     timestamp   not null default now(),
  update_by       varchar(32) not null,
  update_time     timestamp   not null default now()
);

create unique index uk_im_read_cursor
  on im_read_cursor (conversation_id, team_member_id)
  where is_delete = 0;

-- 8.7 im_message_task_link: Message-to-task links (R12 link_type supports SOURCE/RELATED/CARD)
create table im_message_task_link (
  id              varchar(64) primary key,
  message_id      varchar(64) not null,
  conversation_id varchar(64) not null,
  task_id         varchar(64) not null,
  link_type       varchar(16) not null,
  file_ids        jsonb,
  is_delete       int2        not null default 0,
  create_by       varchar(32) not null,
  create_time     timestamp   not null default now(),
  update_by       varchar(32) not null,
  update_time     timestamp   not null default now()
);

create unique index uk_msg_task
  on im_message_task_link (message_id, task_id)
  where is_delete = 0;

create index idx_msg_task_link_task
  on im_message_task_link (task_id)
  where is_delete = 0;
