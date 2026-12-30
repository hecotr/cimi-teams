-- Historical evaluation, independent of the formal task and model deployment paths.
create table mb_evaluation (
  id varchar(64) primary key,
  team_id varchar(64) not null,
  request_key varchar(64) not null,
  definition jsonb not null,
  status varchar(24) not null check(status in ('PENDING','APPROVED','REJECTED','TRIAL','ADOPTED','WITHDRAWN')),
  review_note varchar(512),
  reviewer varchar(64),
  trial_start timestamp,
  trial_end timestamp,
  trial_count integer check (trial_count between 1 and 10),
  adopted_at timestamp,
  stopped_at timestamp,
  version integer not null default 1,
  is_delete int2 not null default 0,
  create_by varchar(32) not null,
  create_time timestamp not null,
  update_by varchar(32) not null,
  update_time timestamp not null,
  unique (team_id,create_by,request_key)
);

create index idx_mb_evaluation_team_time on mb_evaluation(team_id,create_time desc) where is_delete=0;
create index idx_mb_discussion_trial on mb_activation(team_id,ended_at,id)
  where task_id is null and status='SUCCEEDED' and final_message_id is not null and is_delete=0;
