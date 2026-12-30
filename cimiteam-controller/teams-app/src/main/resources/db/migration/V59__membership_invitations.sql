create table org_membership_invitation (
  id varchar(64) primary key,
  project_id varchar(64) not null,
  team_id varchar(64) references org_team (id),
  user_id varchar(64) not null,
  member_role varchar(16) not null check (member_role in ('ADMIN', 'MEMBER', 'VIEWER')),
  status varchar(16) not null check (status in ('PENDING','ACCEPTED','DECLINED','REVOKED')),
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64) not null,
  update_time timestamp not null default now()
);
create unique index uk_membership_invitation_open
  on org_membership_invitation (project_id, team_id, user_id) nulls not distinct
  where is_delete = 0 and status = 'PENDING';
create index idx_membership_invitation_recipient
  on org_membership_invitation (user_id) where is_delete = 0 and status = 'PENDING';
