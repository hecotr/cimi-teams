alter table tk_task add column coordination varchar(20) not null default 'INHERIT'
  check (coordination in ('INHERIT','AUTO','LEADER','SELF_ORGANIZED','ROUNDTABLE','SWARM'));
