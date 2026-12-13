create table mb_verification_source (
 id varchar(64) primary key,
 verification_id varchar(64) not null,
 member_id varchar(64) not null,
 source_type varchar(16) not null,
 source_id varchar(64) not null,
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now()
);
create unique index uq_mb_verification_source
 on mb_verification_source(verification_id,member_id,source_type,source_id) where is_delete=0;
