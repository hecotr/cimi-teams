alter table int_pack_delegation
  add column submitted_versions jsonb,
  add column affected_versions jsonb not null default '[]'::jsonb,
  add column rework_plan jsonb;
