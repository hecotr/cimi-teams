-- Platform definitions retain their own unique names. Each team owns its private definitions.
create unique index uk_def_platform_name
  on def_collab_definition (name)
  where is_delete = 0 and team_id is null;

create unique index uk_def_team_name
  on def_collab_definition (team_id, name)
  where is_delete = 0 and team_id is not null;

drop index uk_def_collab_definition_name;
