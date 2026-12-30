create table ops_pilot_sample (
 id varchar(64) primary key,
 scenario varchar(32) not null,
 route varchar(32) not null,
 sample_key varchar(128) not null,
 revision integer not null,
 sample jsonb not null,
 is_delete int2 not null default 0,
 create_by varchar(64) not null,
 create_time timestamp not null default now(),
 update_by varchar(64) not null,
 update_time timestamp not null default now(),
 unique(scenario,route,sample_key)
);
