create table nt_external_delivery (
 id varchar(64) primary key,
 notification_id varchar(64) not null references nt_notification(id),
 channel varchar(32) not null check(channel in ('EMAIL','ENTERPRISE_IM')),
 status varchar(16) not null default 'PENDING',
 attempts int not null default 0,
 due_at timestamptz not null,
 is_delete int2 not null default 0,
 create_by varchar(64), create_time timestamp not null default now(),
 update_by varchar(64), update_time timestamp not null default now(),
 unique(notification_id,channel)
);
create index idx_nt_delivery_due on nt_external_delivery(due_at,id)
 where status in ('PENDING','SENDING') and is_delete=0;
