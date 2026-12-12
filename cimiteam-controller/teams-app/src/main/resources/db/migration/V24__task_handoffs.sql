create table tk_handoff(
id varchar(64) primary key,
task_id varchar(64) not null references tk_task(id),
task_version integer not null,
from_member varchar(64) not null,
to_member varchar(64) not null,
summary text not null,
progress text not null,
artifact_versions jsonb not null,
is_delete int2 not null default 0,
create_by varchar(32) not null,
create_time timestamp not null default now(),
update_by varchar(32) not null,
update_time timestamp not null default now(),
unique(task_id,task_version)
);
