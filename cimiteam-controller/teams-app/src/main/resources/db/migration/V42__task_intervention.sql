create table ops_intervention(
 id varchar(64) primary key,
 task_id varchar(64) not null,
 task_version integer not null,
 command varchar(16) not null check(command in ('UNBLOCK','RESUME')),
 reason varchar(512) not null,
 decision varchar(16) check(decision in ('APPROVE','REJECT')),
 review_note varchar(512),
 is_delete int2 not null default 0,
 create_by varchar(64) not null,
 create_time timestamp not null default now(),
 update_by varchar(64) not null,
 update_time timestamp not null default now(),
 check(decision is null or update_by<>create_by)
);
create unique index ops_intervention_pending on ops_intervention(task_id,task_version) where decision is null and is_delete=0;
