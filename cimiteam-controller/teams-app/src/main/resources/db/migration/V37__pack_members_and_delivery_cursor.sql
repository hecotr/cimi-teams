alter table prj_project add column pack_revision bigint not null default 0,
  add column pack_roster jsonb;
alter table prj_project_member add column pack_managed boolean not null default false;
alter table im_read_cursor add column last_delivered_seq bigint not null default 0;
