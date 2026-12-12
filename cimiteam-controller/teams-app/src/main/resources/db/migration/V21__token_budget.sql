alter table bg_usage_ledger add column cached_tokens bigint not null default 0 check(cached_tokens>=0);
create table bg_token_budget(
 id varchar(64) primary key,
 team_id varchar(64) not null,
 root_task_id varchar(64),
 token_limit bigint not null check(token_limit>0),
 version integer not null default 1,
 todo_id varchar(64),
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now()
);
create unique index uk_bg_token_scope on bg_token_budget(team_id,coalesce(root_task_id,'')) where is_delete=0;
