create table mb_agent_trial(
 id varchar(64) primary key,
 team_id varchar(64) not null,
 member_id varchar(64) not null,
 request_key varchar(96) not null,
 task_id varchar(64) not null unique references tk_task(id),
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now(),
 unique(team_id,member_id,create_by,request_key)
);
create index mb_finished_by_task on mb_activation(task_id,ended_at desc)
 where is_delete=0 and status='SUCCEEDED' and task_id is not null;
create unique index ap_stalled_once on ap_human_todo(task_id,target_version)
 where target_type='STALLED_TASK' and is_delete=0;
