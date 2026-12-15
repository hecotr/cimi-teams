-- Bindings are provisioned by trusted operators, never inferred from display names.
CREATE TABLE int_feishu_binding (
 id varchar(64) PRIMARY KEY,
 app_id varchar(128) NOT NULL, tenant_key varchar(128) NOT NULL, chat_id varchar(128) NOT NULL,
 team_id varchar(64) NOT NULL, conversation_id varchar(64) NOT NULL,
 users jsonb NOT NULL CHECK (jsonb_typeof(users)='object'),
 agents jsonb NOT NULL CHECK (jsonb_typeof(agents)='object'),
 is_delete int2 NOT NULL DEFAULT 0,
 create_by varchar(64), create_time timestamp NOT NULL DEFAULT now(),
 update_by varchar(64), update_time timestamp NOT NULL DEFAULT now(),
 UNIQUE(app_id,tenant_key,chat_id)
);
CREATE TABLE int_feishu_receipt (
 id varchar(64) PRIMARY KEY,
 app_id varchar(128) NOT NULL, tenant_key varchar(128) NOT NULL, message_id varchar(128) NOT NULL,
 is_delete int2 NOT NULL DEFAULT 0,
 create_by varchar(64), create_time timestamp NOT NULL DEFAULT now(),
 update_by varchar(64), update_time timestamp NOT NULL DEFAULT now(),
 UNIQUE(app_id,tenant_key,message_id)
);
