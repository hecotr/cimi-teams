-- Notification module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §15.2.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

-- 15.2 nt_notification: In-app notifications (NT-001 ~ NT-003)
create table nt_notification (
  id          varchar(64)   primary key,
  user_id     varchar(64)   not null,
  category    varchar(32)   not null,
  type        varchar(32)   not null,
  priority    varchar(16)   not null default 'NORMAL',
  title       varchar(256)  not null,
  body        varchar(1024) not null,
  ref_type    varchar(32),
  ref_id      varchar(64),
  link        varchar(512),
  is_read     int2          not null default 0,
  read_at     timestamp,
  is_delete   int2          not null default 0,
  create_by   varchar(32)   not null,
  create_time timestamp     not null default now(),
  update_by   varchar(32)   not null,
  update_time timestamp     not null default now()
);

create index idx_nt_notification_user_read_time
  on nt_notification (user_id, is_read, create_time desc)
  where is_delete = 0;

create index idx_nt_notification_user_time
  on nt_notification (user_id, create_time desc)
  where is_delete = 0;

create index idx_nt_notification_user_unread
  on nt_notification (user_id)
  where is_delete = 0 and is_read = 0;

create index idx_nt_notification_user_category_time
  on nt_notification (user_id, category, create_time desc)
  where is_delete = 0;
