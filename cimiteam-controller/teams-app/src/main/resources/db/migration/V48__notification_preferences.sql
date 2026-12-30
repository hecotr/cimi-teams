create table nt_preference (
  id varchar(64) primary key,
  user_id varchar(64) not null unique,
  settings jsonb not null,
  version integer not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now()
);

create table nt_push_batch (
  id varchar(64) primary key,
  user_id varchar(64) not null,
  category varchar(32) not null,
  type varchar(32) not null,
  due_at timestamptz not null,
  notification_ids varchar(64)[] not null,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now(),
  unique(user_id,category,type)
);
create index idx_nt_push_batch_due on nt_push_batch(due_at);
