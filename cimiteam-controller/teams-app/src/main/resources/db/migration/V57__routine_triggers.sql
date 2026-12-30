-- A draft has no next_at. Enabling a rule explicitly starts a new schedule.
create table routine_rule (
    id varchar(64) primary key,
    project_id varchar(64) not null,
    owner_id varchar(64) not null,
    client_key varchar(64) not null,
    spec jsonb not null,
    status varchar(16) not null check (status in ('草稿', '已启用', '已暂停', '已归档')),
    version integer not null default 1,
    next_at timestamptz,
    is_delete smallint not null default 0,
    create_by varchar(64) not null,
    create_time timestamp not null default now(),
    update_by varchar(64) not null,
    update_time timestamp not null default now(),
    unique (project_id, owner_id, client_key)
);
create index idx_routine_rule_due on routine_rule (next_at) where status = '已启用';

-- One durable receipt per source occurrence, also used for queueing and retries.
create table routine_run (
    id varchar(64) primary key,
    rule_id varchar(64) not null references routine_rule(id),
    rule_version integer not null,
    trigger_key varchar(256) not null,
    trigger_type varchar(32) not null,
    event_id varchar(192) not null,
    action varchar(32) not null,
    actor varchar(64) not null,
    status varchar(16) not null,
    task_id varchar(64),
    reason text not null default '',
    attempt integer not null default 0,
    due_at timestamptz,
    occurred_at timestamptz not null default now(),
    is_delete smallint not null default 0,
    create_by varchar(64) not null,
    create_time timestamp not null default now(),
    update_by varchar(64) not null,
    update_time timestamp not null default now(),
    unique (rule_id, trigger_key)
);
create index idx_routine_run_due on routine_run (due_at) where due_at is not null;
create index idx_routine_run_history on routine_run (rule_id, occurred_at desc);
