alter table def_collab_definition_version add column reviewers jsonb not null default '[]' check(jsonb_typeof(reviewers)='array');
alter table mb_review_subscription add column enabled boolean not null default true;
alter table mb_mailbox_item add column last_wake_time timestamp;
