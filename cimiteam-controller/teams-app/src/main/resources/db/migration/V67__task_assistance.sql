alter table th_offer add column pinned boolean not null default false;

-- A temporary invitation grants access to this excerpt only. It never creates team membership.
create table th_assistance (
  id varchar(64) primary key,
  project_id varchar(64) not null,
  team_id varchar(64) not null,
  task_id varchar(64) not null,
  recipient_id varchar(64) not null,
  client_key varchar(64) not null,
  duty varchar(256) not null,
  excerpt varchar(4000) not null,
  status varchar(16) not null check (status in ('PENDING','ACCEPTED','DECLINED','RETURNED','ENDED')),
  reply varchar(4000),
  accepted_at timestamp,
  returned_at timestamp,
  version integer not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now(),
  unique (task_id,create_by,client_key)
);
create unique index th_open_assistance on th_assistance (task_id,recipient_id)
  where is_delete=0 and status in ('PENDING','ACCEPTED','RETURNED');
create index th_assistance_recipient on th_assistance (project_id,recipient_id,update_time desc)
  where is_delete=0 and status in ('PENDING','ACCEPTED','RETURNED');
create index th_assistance_task on th_assistance (team_id,task_id,create_time desc);
