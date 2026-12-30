-- Events are committed with their source row. Do not copy restricted paths, message bodies or change values.
create function ev_task_activity() returns trigger language plpgsql as $$
begin
 insert into ev_event_store(id,type,aggregate_type,aggregate_id,team_id,team_session_id,task_id,actor_id,actor_type,payload,create_by,update_by)
 select replace(gen_random_uuid()::text,'-',''),'task.activity','TASK',t.id,t.team_id,t.team_session_id,t.id,new.actor_id,new.actor_type,
 jsonb_build_object('operation',new.operation,'activityId',new.id),'system','system'
 from tk_task t where t.id=new.task_id and t.is_delete=0;
 return new;
end $$;
create trigger ev_task_activity_written after insert on tk_task_activity for each row execute function ev_task_activity();

create function ev_file_activity() returns trigger language plpgsql as $$
declare operation text;
begin
 if tg_op='INSERT' then operation:='CREATE';
 elsif new.is_delete=1 then operation:='DELETE';
 elsif new.rel_path is distinct from old.rel_path then operation:='MOVE';
 else operation:='UPDATE'; end if;
 insert into ev_event_store(id,type,aggregate_type,aggregate_id,team_id,task_id,actor_id,payload,create_by,update_by)
 select replace(gen_random_uuid()::text,'-',''),'file.changed','FILE',new.id,w.team_id,w.task_id,new.update_by,
 jsonb_build_object('operation',operation,'workspaceId',w.id),'system','system'
 from ws_workspace w where w.id=new.workspace_id and w.is_delete=0;
 return new;
end $$;
create trigger ev_file_changed after insert or update of rel_path,sha256,file_service_id,status,is_delete on ws_file
 for each row when (new.workspace_id is not null) execute function ev_file_activity();
