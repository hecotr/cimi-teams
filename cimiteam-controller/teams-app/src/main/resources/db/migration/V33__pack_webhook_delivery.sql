alter table int_pack_event
  add column claim_token uuid,
  add column delivered boolean not null default false,
  add column attempts integer not null default 0,
  add column next_retry_at timestamptz,
  add column last_error text,
  add column dead_lettered boolean not null default false;
create index idx_pack_event_delivery on int_pack_event(next_retry_at)
  where delivered = false and dead_lettered = false and is_delete = 0;
