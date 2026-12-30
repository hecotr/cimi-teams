create table im_attachment (
  message_id varchar(64) not null references im_message(id),
  position int not null check (position between 0 and 7),
  payload bytea not null check (octet_length(payload) <= 1048576),
  create_by varchar(64) not null,
  create_time timestamp not null default now(),
  primary key (message_id, position)
);
