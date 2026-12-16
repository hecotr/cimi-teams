alter table im_message add column edit_version integer not null default 0;
create table im_message_revision(
 id varchar(64) primary key,
 message_id varchar(64) not null references im_message(id),
 revision integer not null,
 content jsonb not null,
 content_text text,
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now(),
 unique(message_id,revision)
);
create table im_message_mark(
 id varchar(64) primary key,
 message_id varchar(64) not null references im_message(id),
 kind varchar(16) not null,
 owner_id varchar(64) not null,
 is_delete int2 not null default 0,
 create_by varchar(32) not null,
 create_time timestamp not null default now(),
 update_by varchar(32) not null,
 update_time timestamp not null default now(),
 unique(message_id,kind,owner_id)
);
alter table im_conversation add column admins_only boolean not null default false, add column agent_initiation boolean not null default true;
