create table def_workflow_draft (
 id varchar(64) primary key,
 team_id varchar(64) not null,
 revision varchar(32) not null,
 payload jsonb not null,
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now()
);
create unique index uq_workflow_draft_team on def_workflow_draft(team_id) where is_delete=0;

alter table def_collab_definition_version
 add column default_completion_criteria text,
 add column default_acceptance_mode varchar(16) not null default 'SELF'
 check(default_acceptance_mode in ('SELF','MANUAL'));
