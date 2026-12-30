create table qry_recent_visit (
 id varchar(64) primary key, user_id varchar(64) not null, kind varchar(24) not null,
 ref_id varchar(64) not null, is_delete int2 not null default 0,
 create_by varchar(32) not null, create_time timestamp not null default now(),
 update_by varchar(32) not null, update_time timestamp not null default now(),
 unique(user_id,kind,ref_id)
);
create index idx_recent_by_user on qry_recent_visit(user_id,update_time desc,id);
