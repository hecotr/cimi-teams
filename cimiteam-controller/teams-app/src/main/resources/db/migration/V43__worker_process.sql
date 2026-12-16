create table mb_worker_process(
 id varchar(64) primary key,
 worker_id varchar(128) not null,
 member_session_id varchar(64) not null,
 idle_seconds bigint not null check(idle_seconds>=0),
 observed_at timestamp not null default now(),
 stop_requested_at timestamp,
 stopped_at timestamp,
 is_delete int2 not null default 0,
 create_by varchar(32) not null default 'system',
 create_time timestamp not null default now(),
 update_by varchar(64) not null default 'system',
 update_time timestamp not null default now()
);
create index mb_process_running on mb_worker_process(worker_id,observed_at) where stopped_at is null;
