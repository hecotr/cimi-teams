-- Optional cumulative limits over settled Cimi Teams usage, including non-model workers.
alter table bg_token_budget
    add column turn_limit bigint check (turn_limit > 0),
    add column active_exec_limit_ms bigint check (active_exec_limit_ms > 0);
