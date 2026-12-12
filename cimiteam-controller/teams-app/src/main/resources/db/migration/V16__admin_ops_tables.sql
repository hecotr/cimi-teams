-- Admin & Ops module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2, §16.1, §16.3, §18.8.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

-- 16.1 sys_config: System configuration key-value store (AD-007, AD-011)
create table sys_config (
  id          varchar(64)  primary key,
  key         varchar(128) not null,
  value       jsonb        not null,
  description varchar(256),
  version     int4         not null default 0,
  is_delete   int2         not null default 0,
  create_by   varchar(32)  not null,
  create_time timestamp    not null default now(),
  update_by   varchar(32)  not null,
  update_time timestamp    not null default now()
);

create unique index uk_sys_config_key
  on sys_config (key)
  where is_delete = 0;

-- 16.3 ops_dead_letter: Dead letter queue records for failed event consumption (OPS-005, OPS-006)
create table ops_dead_letter (
  id            varchar(64)  primary key,
  consumer      varchar(64)  not null,
  topic         varchar(128) not null,
  partition_no  int4         not null,
  offset_no     int8         not null,
  message_key   varchar(256),
  event_id      varchar(64),
  payload       jsonb,
  error_message text,
  attempts      int4         not null default 1,
  status        varchar(16)  not null default 'NEW',
  handled_by    varchar(64),
  handled_at    timestamp,
  is_delete     int2         not null default 0,
  create_by     varchar(32)  not null,
  create_time   timestamp    not null default now(),
  update_by     varchar(32)  not null,
  update_time   timestamp    not null default now()
);

create unique index uk_dlt
  on ops_dead_letter (topic, partition_no, offset_no)
  where is_delete = 0;

create index idx_ops_dead_letter_status_time
  on ops_dead_letter (status, create_time desc)
  where is_delete = 0;

-- Seed Phase 1 built-in system configurations (idempotent, aligned with §18.8, R16, R20)
insert into sys_config (
  id, key, value, description, version, is_delete, create_by, update_by
)
values
  (
    '00000000000000000000000000001601',
    'mailbox.wake_scan.interval_ms',
    '1000'::jsonb,
    'Mailbox 周期唤醒扫描间隔（毫秒，R16）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001602',
    'worker.alive.interval_seconds',
    '10'::jsonb,
    'Worker 存活心跳上报间隔（秒，R20）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001603',
    'guard.default.max_chain_depth',
    '6'::jsonb,
    '全局默认 Guard 最大链式唤醒深度（AD-007）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001604',
    'guard.default.max_ping_pong_turns',
    '4'::jsonb,
    '全局默认 Guard 最大往返轮次上限（AD-007）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001605',
    'im.recall.window_seconds',
    '120'::jsonb,
    '消息允许撤回的时间窗口（秒，AD-011）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001606',
    'im.message.max_length',
    '20000'::jsonb,
    '单条消息纯文本最大长度（字符）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001607',
    'file.max_size_mb',
    '200'::jsonb,
    '单文件上传大小上限（MB）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001608',
    'todo.permission.timeout_seconds',
    '600'::jsonb,
    '工具权限待办默认超时拒绝时长（秒）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001609',
    'todo.default_due_hours',
    '24'::jsonb,
    '真人待办默认截止小时数',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001610',
    'mailbox.lease.ttl_seconds',
    '60'::jsonb,
    'Mailbox 成员会话租约默认 TTL（秒）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001611',
    'mailbox.debounce.ms',
    '2000'::jsonb,
    '普通聊天触发 Mailbox 默认防抖窗口（毫秒）',
    0, 0, 'system', 'system'
  ),
  (
    '00000000000000000000000000001612',
    'agent.session.idle_reclaim_seconds',
    '900'::jsonb,
    'Agent 会话空闲回收阈值（秒）',
    0, 0, 'system', 'system'
  )
on conflict (id) do nothing;
