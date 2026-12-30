-- An explicit offer is addressed to one caller. Revoking it also closes open requests.
create table th_offer (
  id varchar(64) primary key,
  provider_id varchar(64) not null,
  caller_id varchar(64) not null,
  purpose varchar(500) not null,
  status varchar(16) not null check (status in ('ACTIVE','PAUSED','REVOKED')),
  version integer not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now(),
  check (provider_id <> caller_id),
  unique (provider_id,caller_id)
);
create index th_offer_caller on th_offer (caller_id,update_time desc);

create table th_request (
  id varchar(64) primary key,
  offer_id varchar(64) not null references th_offer(id),
  offer_version integer not null,
  client_key varchar(64) not null,
  source_task_id varchar(64),
  provider_task_id varchar(64) unique,
  title varchar(200) not null,
  summary varchar(4000) not null,
  return_scope varchar(1000) not null,
  due_at timestamp,
  budget numeric(12,2) not null check (budget >= 0),
  status varchar(16) not null check (status in
    ('SENT','NEEDS_INFO','ACCEPTED','REJECTED','FAILED','CANCELLED','RETURNED','CONFIRMED','REVOKED')),
  version integer not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now(),
  unique (offer_id,create_by,client_key)
);
create unique index th_one_open_request on th_request (offer_id,source_task_id)
  where status in ('SENT','NEEDS_INFO','ACCEPTED','RETURNED') and is_delete=0;
create index th_request_by_offer on th_request (offer_id,update_time desc);

-- Append-only, explicitly shared messages. No private task events or conversations are copied.
create table th_receipt (
  id varchar(64) primary key,
  request_id varchar(64) not null references th_request(id),
  version integer not null,
  team_id varchar(64) not null,
  action varchar(24) not null,
  note varchar(4000) not null,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now(),
  unique (request_id,version)
);
