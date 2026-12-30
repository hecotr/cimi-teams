create table gr_team_resource (
 id varchar(64) primary key, team_id varchar(64) not null,
 kind varchar(32) not null, resource varchar(128) not null, operation varchar(64) not null,
 approval_required boolean not null,
 is_delete int2 not null default 0, create_by varchar(32) not null, create_time timestamp not null default now(),
 update_by varchar(32) not null, update_time timestamp not null default now()
);
create unique index uq_gr_resource on gr_team_resource(team_id,kind,resource,operation) where is_delete=0;

create table gr_task_scope (
 id varchar(64) primary key, team_id varchar(64) not null, task_id varchar(64) not null unique,
 grant_ids jsonb not null, version integer not null default 1,
 is_delete int2 not null default 0, create_by varchar(32) not null, create_time timestamp not null default now(),
 update_by varchar(32) not null, update_time timestamp not null default now()
);
create table gr_resource_request (
 id varchar(64) primary key, grant_id varchar(64) not null references gr_team_resource(id),
 task_id varchar(64) not null, member_id varchar(64) not null, todo_id varchar(64) not null, lineage jsonb not null,
 is_delete int2 not null default 0, create_by varchar(32) not null, create_time timestamp not null default now(),
 update_by varchar(32) not null, update_time timestamp not null default now(),
 unique(grant_id,task_id,member_id)
);
create table gr_resource_use (
 id varchar(64) primary key, grant_id varchar(64) not null references gr_team_resource(id),
 activation_id varchar(64) not null, task_id varchar(64) not null, lineage jsonb not null,
 member_id varchar(64) not null, member_session_id varchar(64) not null,
 is_delete int2 not null default 0, create_by varchar(32) not null, create_time timestamp not null default now(),
 update_by varchar(32) not null, update_time timestamp not null default now(),
 unique(grant_id,activation_id)
);
create index idx_gr_use_activation on gr_resource_use(activation_id);
