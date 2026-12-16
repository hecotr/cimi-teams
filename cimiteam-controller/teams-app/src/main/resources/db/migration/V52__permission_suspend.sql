-- Capability is opt-in. Retain administrator-controlled provider status and configuration.
update agt_provider set capabilities=capabilities || '{"yieldSuspend":true}'::jsonb,
 name='Cimi Harness',version=version+1,update_time=now(),update_by='system'
 where code='CIMI_HARNESS' and is_delete=0;
alter table mb_activation add column suspended_todo_id varchar(64);
create unique index uk_mb_waiting_session on mb_activation(member_session_id)
 where suspended_todo_id is not null and is_delete=0;
