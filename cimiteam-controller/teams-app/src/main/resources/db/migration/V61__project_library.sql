create table wb_library_revision (
  project_id varchar(64) not null,
  kind varchar(16) not null check (kind in ('FILE','RESOURCE')),
  client_key varchar(64) not null,
  revision int not null check (revision > 0),
  owner_id varchar(64) not null,
  team_id varchar(64),
  task_id varchar(64),
  content jsonb not null check (jsonb_typeof(content) = 'object'),
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  primary key(project_id, kind, client_key, revision)
);
