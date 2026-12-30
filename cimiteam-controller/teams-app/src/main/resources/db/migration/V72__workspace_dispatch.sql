-- A project is the workbench workspace. Limits apply to all of its teams.
create table mb_dispatch_quota (
  id varchar(64) primary key,
  period varchar(16) not null check (period in ('TOTAL', 'MONTH', 'DAY')),
  concurrency int4 check (concurrency > 0),
  turns bigint check (turns > 0),
  active_ms bigint check (active_ms > 0),
  tokens bigint check (tokens > 0),
  version int4 not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(32) not null,
  create_time timestamp not null default now(),
  update_by varchar(32) not null,
  update_time timestamp not null default now()
);

-- Keep one source of truth for pending work, including recall and reassignment.
alter table mb_mailbox_item
  add column queue_project_id varchar(64),
  add column queue_team_id varchar(64),
  add column queue_reason varchar(40),
  add column queued_at timestamp;
create index idx_mb_project_waiting on mb_mailbox_item
  (queue_project_id, priority, create_time, id)
  where status='READY' and queue_reason is not null and is_delete=0;
create index idx_mb_project_inflight on mb_activation (team_id, id)
  where status in ('CLAIMED','SUBMITTED','RUNNING','UNKNOWN') and is_delete=0;
