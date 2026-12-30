alter table gr_delegation
  add column version integer not null default 0,
  add column reminded_at timestamptz,
  add column expired_at timestamptz;
create index idx_gr_delegation_due on gr_delegation(expires_at)
  where revoked_at is null and expired_at is null and is_delete=0;
