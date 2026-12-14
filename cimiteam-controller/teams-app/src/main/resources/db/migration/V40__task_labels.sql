alter table tk_task add column labels jsonb not null default '[]' check(jsonb_typeof(labels)='array');
