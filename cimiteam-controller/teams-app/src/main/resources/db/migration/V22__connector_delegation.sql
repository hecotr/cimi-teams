create table gr_delegation(
id varchar(64) primary key,
team_id varchar(64) not null,
task_id varchar(64) not null,
root_task_id varchar(64) not null,
member_id varchar(64) not null,
connector varchar(128) not null,
operation varchar(64) not null,
expires_at timestamptz not null,
revoked_at timestamptz,
is_delete int2 not null default 0,
create_by varchar(32) not null,
create_time timestamp not null default now(),
update_by varchar(32) not null,
update_time timestamp not null default now()
);
create index idx_gr_delegation_owner on gr_delegation(create_by,expires_at) where revoked_at is null and is_delete=0;
