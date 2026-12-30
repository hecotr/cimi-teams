create table tk_stage_hook_log(
 id varchar(64) primary key,
 task_id varchar(64) not null,
 workflow_version_id varchar(64) not null,
 stage_index integer not null,
 stage_revision integer not null,
 result varchar(16) not null,
 elapsed_nanos bigint not null,
 reason varchar(256),
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now()
);
create index idx_stage_hook_task on tk_stage_hook_log(task_id,create_time);
