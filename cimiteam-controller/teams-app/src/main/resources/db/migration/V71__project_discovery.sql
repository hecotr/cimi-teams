alter table prj_project add column discoverable boolean not null default false;
create index idx_prj_project_discoverable on prj_project (create_time desc)
  where discoverable and status = 'ACTIVE' and is_delete = 0;

create table prj_join_request (
  id varchar(64) primary key,
  project_id varchar(64) not null references prj_project (id),
  user_id varchar(64) not null,
  status varchar(16) not null check (status in ('PENDING', 'APPROVED', 'DECLINED', 'CANCELLED')),
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now()
);
create unique index uk_prj_join_request_pending on prj_join_request (project_id, user_id)
  where status = 'PENDING' and is_delete = 0;
