alter table agt_agent_definition
  add column project_id varchar(64),
  add column client_key varchar(64),
  add column private_user_id varchar(64),
  add constraint ck_agent_scope check (
    (project_id is null and client_key is null and private_user_id is null)
    or (project_id is not null and client_key is not null)
  );

drop index uk_agt_agent_definition_name;
create unique index uk_agt_agent_definition_name
  on agt_agent_definition (project_id, private_user_id, name) nulls not distinct
  where is_delete = 0;
create unique index uk_agt_project_client_key
  on agt_agent_definition (project_id, client_key)
  where is_delete = 0 and project_id is not null;

alter table org_team
  add column client_key varchar(64),
  add column direct_agent_id varchar(64);
create unique index uk_org_team_client_key
  on org_team (project_id, client_key) where is_delete = 0 and client_key is not null;
create unique index uk_org_team_direct
  on org_team (project_id, owner_user_id, direct_agent_id)
  where is_delete = 0 and direct_agent_id is not null;
