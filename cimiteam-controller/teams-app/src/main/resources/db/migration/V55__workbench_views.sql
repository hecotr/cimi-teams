create table wb_user_view (
  id varchar(64) primary key,
  user_id varchar(64) not null,
  project_id varchar(64) not null,
  section varchar(32) not null,
  content jsonb not null check (jsonb_typeof(content) = 'object'),
  version integer not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(32) not null,
  create_time timestamp not null default now(),
  update_by varchar(32) not null,
  update_time timestamp not null default now(),
  unique (user_id, project_id, section)
);
