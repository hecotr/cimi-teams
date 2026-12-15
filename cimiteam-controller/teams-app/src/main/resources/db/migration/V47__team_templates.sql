create table def_team_template (
  id varchar(64) primary key,
  project_id varchar(64) not null,
  owner_user_id varchar(64) not null,
  visibility varchar(16) not null check (visibility in ('PRIVATE','PROJECT')),
  version integer not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now()
);
create index idx_team_template_project on def_team_template(project_id,update_time desc) where is_delete=0;

create table def_team_template_revision (
  id varchar(64) primary key,
  template_id varchar(64) not null references def_team_template(id),
  version integer not null,
  name varchar(64) not null,
  configuration jsonb not null,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now(),
  unique(template_id,version)
);
