create table bg_platform_quota(
 id varchar(64) primary key,
 global_tokens bigint check(global_tokens>0),
 default_team_tokens bigint check(default_team_tokens>0),
 version integer not null default 0,
 is_delete int2 not null default 0,
 create_by varchar(32) not null default 'system',
 create_time timestamp not null default now(),
 update_by varchar(32) not null default 'system',
 update_time timestamp not null default now()
);
insert into bg_platform_quota(id) values('platform');
