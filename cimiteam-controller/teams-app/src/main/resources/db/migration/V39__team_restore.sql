alter table org_team add column status_before_archive varchar(16);
alter table im_conversation add column archived_with_team boolean not null default false;
