-- Preserve public todo IDs. Leave ambiguous historical links for manual reconciliation.
with links as (
 select target_id, activation_id, min(id) as todo_id
 from ap_human_todo where kind='PERMISSION_APPROVAL' and target_type='PERMISSION_DECISION' and is_delete=0
 group by target_id,activation_id having count(*)=1
), repairs as (
 select d.id,d.member_session_id,d.todo_id as old_id,l.todo_id
 from agt_permission_decision d join links l on d.id=l.target_id and d.activation_id=l.activation_id
 where d.is_delete=0 and d.todo_id is distinct from l.todo_id
 and not exists(select 1 from agt_permission_decision x where x.todo_id=l.todo_id and x.is_delete=0)
 and not exists(select 1 from agt_permission_decision x where x.todo_id=d.todo_id and x.id<>d.id and x.is_delete=0)
 and not exists(select 1 from ap_human_todo t where t.id=d.todo_id)
), fixed as (
 update agt_permission_decision d set todo_id=r.todo_id,update_time=now()
 from repairs r where d.id=r.id returning r.member_session_id,r.old_id,r.todo_id
)
update agt_session_permission_rule p set source_todo_id=f.todo_id,update_time=now()
from fixed f where p.member_session_id=f.member_session_id and p.source_todo_id=f.old_id;
