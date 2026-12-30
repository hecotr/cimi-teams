alter table def_collab_definition add column team_id varchar(64);
create unique index uk_def_active_team on def_collab_definition(team_id) where is_delete=0 and status='ACTIVE';
alter table def_collab_definition_version add column stages jsonb not null default '[]' check(jsonb_typeof(stages)='array');

alter table tk_task add column workflow_version_id varchar(64),
 add column stage_index integer not null default 0 check(stage_index>=0),
 add column stage_revision integer not null default 0,
 add column stage_approved boolean not null default false;
