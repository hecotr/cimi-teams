alter table int_pack_delegation add column team_version_id varchar(64);
create table int_pack_team_access (
 id varchar(64) primary key,
 team_id varchar(64) not null,
 pack_project varchar(128) not null,
 team_version_id varchar(64) not null,
 definition_version_id varchar(64) not null,
 enabled boolean not null,
 is_delete int2 not null default 0,
 create_by varchar(64) not null,
 create_time timestamp not null default now(),
 update_by varchar(64) not null,
 update_time timestamp not null default now(),
 unique(team_id,pack_project)
);
