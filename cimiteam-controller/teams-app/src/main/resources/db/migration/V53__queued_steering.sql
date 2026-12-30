create table mb_steer (
  id varchar(64) primary key,
  activation_id varchar(64) not null references mb_activation(id),
  request_id varchar(64) not null,
  instruction varchar(2000) not null,
  is_delete int2 not null default 0,
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  update_by varchar(64),
  update_time timestamp not null default now(),
  unique(activation_id, create_by, request_id)
);
