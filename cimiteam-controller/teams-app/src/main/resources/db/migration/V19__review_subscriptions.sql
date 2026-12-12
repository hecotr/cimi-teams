create table mb_review_subscription(
 id varchar(64) primary key,
 task_id varchar(64) not null,
 member_id varchar(64) not null,
 expires_at timestamptz not null,
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now(),
 unique(task_id,member_id)
);
