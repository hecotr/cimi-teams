alter table def_collab_definition_version add column roundtable jsonb;
create index idx_tk_root_conversation on tk_task(team_id,conversation_id)
 where parent_id is null and is_delete=0;

create table rt_roundtable (
 id varchar(64) primary key references sess_team_session(id),
 completed_turns bigint not null default 0 check(completed_turns >= 0),
 waiting_for varchar(64),
 status varchar(16) not null check(status in ('RUNNING','COMPLETED','STOPPED','GUARD_BLOCKED','INACTIVE')),
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now()
);
