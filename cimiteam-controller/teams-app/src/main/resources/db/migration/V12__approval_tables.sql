-- Approval & Human Todo module tables aligned with docs/architecture/java/phase1-db-schema.md §0.2 & §12.
-- All tables include the 6 mandatory common columns:
--   id, is_delete, create_by, create_time, update_by, update_time.

-- 12.1 ap_human_todo: Unified human todos (TD-001 ~ 008, TD-020 ~ 023, TD-033, AG-065, R21, R29, R30)
create table ap_human_todo (
  id                     varchar(64)  primary key,
  kind                   varchar(32)  not null,
  title                  varchar(256) not null,
  content                jsonb        not null default '{}'::jsonb,
  team_id                varchar(64)  not null,
  team_session_id        varchar(64),
  task_id                varchar(64),
  target_type            varchar(32),
  target_id              varchar(64),
  target_version         int4,
  requested_by_member_id varchar(64),
  activation_id          varchar(64),
  assignee_user_id       varchar(64)  not null,
  escalate_to_user_id    varchar(64),
  due_at                 timestamp,
  escalated_at           timestamp,
  status                 varchar(16)  not null default 'OPEN',
  decision               varchar(32),
  decision_comment       text,
  decided_by             varchar(64),
  decided_at             timestamp,
  decided_via            varchar(16),
  void_reason            varchar(256),
  card_message_id        varchar(64),
  read_at                timestamp,
  version                int4         not null default 0,
  is_delete              int2         not null default 0,
  create_by              varchar(32)  not null,
  create_time            timestamp    not null default now(),
  update_by              varchar(32)  not null,
  update_time            timestamp    not null default now(),
  constraint ck_ap_human_todo_status check (status in ('OPEN', 'DECIDED', 'EXPIRED', 'VOIDED'))
);

create index idx_todo_assignee_open
  on ap_human_todo (assignee_user_id, due_at)
  where status = 'OPEN' and is_delete = 0;

create index idx_ap_human_todo_assignee_status_time
  on ap_human_todo (assignee_user_id, status, create_time desc)
  where is_delete = 0;

create index idx_ap_human_todo_task
  on ap_human_todo (task_id)
  where task_id is not null and is_delete = 0;

create index idx_ap_human_todo_target
  on ap_human_todo (target_type, target_id)
  where target_id is not null and is_delete = 0;

create index idx_ap_human_todo_activation_open
  on ap_human_todo (activation_id)
  where activation_id is not null and status = 'OPEN' and is_delete = 0;

create index idx_ap_human_todo_overdue
  on ap_human_todo (due_at)
  where status = 'OPEN' and due_at is not null and is_delete = 0;

-- 12.2 ap_approval_decision: Auditable unique decision records (TD-003, TD-023)
create table ap_approval_decision (
  id                  varchar(64) primary key,
  todo_id             varchar(64) not null references ap_human_todo(id),
  team_id             varchar(64) not null,
  task_id             varchar(64),
  todo_kind           varchar(32) not null,
  decision            varchar(32) not null,
  comment             text,
  decided_by          varchar(64) not null,
  decided_via         varchar(16) not null,
  decided_at          timestamp   not null,
  remember_in_session boolean     not null default false,
  pattern_hint        varchar(512),
  target_type         varchar(32),
  target_id           varchar(64),
  is_delete           int2        not null default 0,
  create_by           varchar(32) not null,
  create_time         timestamp   not null default now(),
  update_by           varchar(32) not null,
  update_time         timestamp   not null default now()
);

create unique index uk_ap_approval_decision_todo
  on ap_approval_decision (todo_id)
  where is_delete = 0;

create index idx_ap_approval_decision_task
  on ap_approval_decision (task_id, decided_at desc)
  where task_id is not null and is_delete = 0;

create index idx_ap_approval_decision_team
  on ap_approval_decision (team_id, decided_at desc)
  where is_delete = 0;

-- 12.3 ap_acceptance_record: Human acceptance records bound to artifact versions (TD-030, TD-033 ~ 037)
create table ap_acceptance_record (
  id                     varchar(64) primary key,
  team_id                varchar(64) not null,
  task_id                varchar(64) not null,
  round                  int4        not null default 1,
  purpose                varchar(32) not null default 'DELIVERY',
  method                 varchar(16) not null default 'MANUAL',
  artifact_version_id    varchar(64) not null,
  artifact_version_ids   jsonb       not null default '[]'::jsonb,
  input_hash             varchar(64) not null,
  submitted_by_member_id varchar(64) not null,
  submit_note            text,
  status                 varchar(16) not null default 'PENDING',
  reason                 text,
  rework_target          varchar(256),
  decided_by             varchar(64),
  decided_at             timestamp,
  todo_id                varchar(64),
  version                int4        not null default 0,
  is_delete              int2        not null default 0,
  create_by              varchar(32) not null,
  create_time            timestamp   not null default now(),
  update_by              varchar(32) not null,
  update_time            timestamp   not null default now(),
  constraint ck_ap_acceptance_status check (status in ('PENDING', 'PASSED', 'REJECTED', 'SUPERSEDED'))
);

create unique index uk_ap_acceptance_record
  on ap_acceptance_record (task_id, input_hash, purpose, round)
  where is_delete = 0;

create index idx_ap_acceptance_record_task_round
  on ap_acceptance_record (task_id, round desc, create_time desc)
  where is_delete = 0;

create index idx_ap_acceptance_record_todo
  on ap_acceptance_record (todo_id)
  where todo_id is not null and is_delete = 0;

create index idx_ap_acceptance_record_artifact_ver
  on ap_acceptance_record (artifact_version_id)
  where is_delete = 0;
