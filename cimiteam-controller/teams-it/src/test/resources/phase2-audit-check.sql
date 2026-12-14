-- Read-only reconciliation. Run on a consistent snapshot. Historical rows are included.
-- A zero sample count does not establish coverage. Do not fabricate historical audit entries.
with expected(action,resource_id,team_id,actor_id,result) as (
 select 'message.recall',m.id,c.team_id,m.recalled_by,'SUCCESS'
 from im_message m join im_conversation c on c.id=m.conversation_id
 where m.status='RECALLED' and m.is_delete=0
 union all
 select 'todo.decide',todo_id,team_id,decided_by,'SUCCESS'
 from ap_approval_decision where is_delete=0
 union all
 select 'permission.decide',p.id,a.team_id,coalesce(p.decided_by,'system'),
        case when p.decision like 'REJECT%' then 'DENIED' else 'SUCCESS' end
 from agt_permission_decision p join mb_activation a on a.id=p.activation_id
 where p.is_delete=0 and p.decision is not null and p.source not in ('VOIDED','TIMEOUT')
 union all
 select 'grant.resource',id,team_id,create_by,'SUCCESS' from gr_team_resource
 union all
 select 'grant.delegate',id,team_id,create_by,'SUCCESS' from gr_delegation
 union all
 select 'grant.revoke',id,team_id,null,'SUCCESS' from gr_delegation where revoked_at is not null
 union all
 select 'grant.revokeResource',id,team_id,null,'SUCCESS' from gr_team_resource where is_delete=1
), matches as (
 select e.action,e.resource_id,count(l.id) as hits from expected e
 left join aud_audit_log l on l.action=e.action and l.resource_id=e.resource_id and l.team_id=e.team_id
 and l.result=e.result and l.is_delete=0 and (e.actor_id is null or e.actor_id=l.actor_id)
 group by e.action,e.resource_id
), catalog(action) as (
 values ('message.recall'),('todo.decide'),('permission.decide'),('grant.resource'),
 ('grant.delegate'),('grant.revoke'),('grant.revokeResource')
)
select c.action,count(m.resource_id) as samples,count(*) filter(where hits<>1) as anomalies
from catalog c left join matches m on m.action=c.action group by c.action
union all
select 'permission.todo_link',count(*),count(*) filter(where p.id is null or p.todo_id is distinct from t.id)
from ap_human_todo t left join agt_permission_decision p on p.id=t.target_id and p.activation_id=t.activation_id and p.is_delete=0
where t.kind='PERMISSION_APPROVAL' and t.target_type='PERMISSION_DECISION' and t.is_delete=0
order by 1
