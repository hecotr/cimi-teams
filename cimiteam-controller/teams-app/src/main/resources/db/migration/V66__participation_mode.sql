-- 每次任务创建和 Agent 领用独立保存当时的参与上限。旧记录保持原有授权。
alter table tk_task add column participation_mode varchar(16) not null default 'COLLABORATE'
    check (participation_mode in ('CONSULT', 'COLLABORATE', 'AUTONOMOUS', 'REVIEW'));
alter table mb_activation add column participation_mode varchar(16) not null default 'COLLABORATE'
    check (participation_mode in ('CONSULT', 'COLLABORATE', 'AUTONOMOUS', 'REVIEW'));
