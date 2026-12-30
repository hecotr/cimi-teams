create table mb_activation_status_log (
  id varchar(64) primary key default replace(gen_random_uuid()::text, '-', ''),
  activation_id varchar(64) not null references mb_activation(id),
  ordinal bigint generated always as identity,
  status varchar(16) not null,
  status_seq integer not null,
  occurred_at timestamp not null,
  is_delete int2 not null default 0,
  create_by varchar(32) not null default 'system',
  create_time timestamp not null default now(),
  update_by varchar(32) not null default 'system',
  update_time timestamp not null default now()
);
create index idx_activation_status_log on mb_activation_status_log(activation_id, ordinal);

-- Preserve exactly the historical milestones available before this migration.
insert into mb_activation_status_log(activation_id,status,status_seq,occurred_at)
select a.id, m.status, m.seq, m.at_time
from mb_activation a
cross join lateral (values
 (1,'CLAIMED',0,a.claimed_at),
 (2,'RUNNING',0,a.started_at),
 (3,a.status,a.status_seq,a.ended_at)
) m(position_no,status,seq,at_time)
where a.is_delete=0 and m.at_time is not null
order by a.id,m.position_no;

-- Capture all writers, including reconciliation and cancellation CAS updates.
create function mb_log_activation_status() returns trigger language plpgsql as $$
declare
  event_time timestamp;
begin
  if new.is_delete<>0 then return new; end if;
  if tg_op='INSERT' then
    event_time := new.claimed_at;
  elsif new.status=old.status and new.status_seq=old.status_seq then
    return new;
  elsif new.ended_at is distinct from old.ended_at then
    event_time := new.ended_at;
  elsif new.started_at is distinct from old.started_at then
    event_time := new.started_at;
  end if;
  insert into mb_activation_status_log(activation_id,status,status_seq,occurred_at)
  values(new.id,new.status,new.status_seq,coalesce(event_time,clock_timestamp() at time zone 'Asia/Shanghai'));
  return new;
end $$;
create trigger trg_activation_status after insert or update of status,status_seq on mb_activation
for each row execute function mb_log_activation_status();

create table mb_activation_tool_call (
  id varchar(64) primary key default replace(gen_random_uuid()::text, '-', ''),
  activation_id varchar(64) not null references mb_activation(id),
  attempt integer not null,
  seq bigint not null check(seq>0),
  tool_call_id text not null,
  title text,
  kind text,
  status text,
  is_delete int2 not null default 0,
  create_by varchar(32) not null default 'system',
  create_time timestamp not null,
  update_by varchar(32) not null default 'system',
  update_time timestamp not null,
  unique(activation_id,attempt,seq)
);
