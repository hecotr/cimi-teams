create table tk_execution_plan (
  id varchar(64) primary key references tk_task(id),
  task_version int not null,
  proposal jsonb not null,
  todo_id varchar(64) unique,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now(),
  is_delete int2 not null default 0
);
