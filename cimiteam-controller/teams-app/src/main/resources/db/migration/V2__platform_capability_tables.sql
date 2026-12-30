-- Platform capability tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §17.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

-- 17.1 outbox_event: Transactional Outbox for reliable Kafka publication
create table outbox_event (
  id            varchar(64)  primary key,
  topic         varchar(128) not null,
  partition_key varchar(128) not null,
  event_type    varchar(64)  not null,
  payload       jsonb        not null,
  headers       jsonb,
  status        varchar(16)  not null,
  attempts      int          not null default 0,
  next_retry_at timestamp,
  published_at  timestamp,
  is_delete     int2         not null default 0,
  create_by     varchar(32)  not null,
  create_time   timestamp    not null default now(),
  update_by     varchar(32)  not null,
  update_time   timestamp    not null default now()
);

create index idx_outbox_pending on outbox_event (create_time) where status = 'NEW';
create index idx_outbox_retry on outbox_event (next_retry_at) where status in ('NEW', 'FAILED');

-- 17.2 inbox_record: Consumer-side deduplication
create table inbox_record (
  id           varchar(64) primary key,
  consumer     varchar(64) not null,
  event_id     varchar(64) not null,
  processed_at timestamp   not null,
  is_delete    int2        not null default 0,
  create_by    varchar(32) not null,
  create_time  timestamp   not null default now(),
  update_by    varchar(32) not null,
  update_time  timestamp   not null default now()
);

create unique index uk_inbox_consumer_event
  on inbox_record (consumer, event_id)
  where is_delete = 0;
create index idx_inbox_processed_at on inbox_record (processed_at);

-- 17.3 idempotency_record: HTTP / API idempotency storage
create table idempotency_record (
  id            varchar(64)  primary key,
  idem_key      varchar(128) not null,
  principal_id  varchar(64)  not null,
  request_hash  varchar(64)  not null,
  status        varchar(16)  not null,
  response_code int,
  response_body jsonb,
  expires_at    timestamp    not null,
  is_delete     int2         not null default 0,
  create_by     varchar(32)  not null,
  create_time   timestamp    not null default now(),
  update_by     varchar(32)  not null,
  update_time   timestamp    not null default now()
);

create unique index uk_idempotency_key_principal
  on idempotency_record (idem_key, principal_id)
  where is_delete = 0;
create index idx_idempotency_expires_at on idempotency_record (expires_at);
