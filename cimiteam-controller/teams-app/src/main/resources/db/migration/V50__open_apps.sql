CREATE TABLE int_open_app (
 id varchar(64) PRIMARY KEY,
 team_id varchar(64) NOT NULL,
 name varchar(100) NOT NULL,
 digest char(64) UNIQUE NOT NULL,
 revoked boolean NOT NULL DEFAULT false,
 is_delete int2 NOT NULL DEFAULT 0,
 create_by varchar(64) NOT NULL, create_time timestamp NOT NULL DEFAULT now(),
 update_by varchar(64), update_time timestamp NOT NULL DEFAULT now()
);
CREATE INDEX idx_open_team ON int_open_app(team_id, id);
CREATE TABLE int_open_event (
 id varchar(64) PRIMARY KEY,
 app_id varchar(64) NOT NULL REFERENCES int_open_app(id),
 seq bigint GENERATED ALWAYS AS IDENTITY,
 event_id varchar(64) NOT NULL,
 kind varchar(40) NOT NULL, ref_id varchar(64) NOT NULL, status varchar(64),
 is_delete int2 NOT NULL DEFAULT 0,
 create_by varchar(64), create_time timestamp NOT NULL DEFAULT now(),
 update_by varchar(64), update_time timestamp NOT NULL DEFAULT now(),
 UNIQUE(app_id,event_id), UNIQUE(app_id,seq)
);
CREATE TABLE int_open_call (
 id varchar(64) PRIMARY KEY,
 app_id varchar(64) NOT NULL REFERENCES int_open_app(id),
 outcome varchar(32) NOT NULL, after_seq bigint NOT NULL, result_count int NOT NULL,
 is_delete int2 NOT NULL DEFAULT 0,
 create_by varchar(64), create_time timestamp NOT NULL DEFAULT now(),
 update_by varchar(64), update_time timestamp NOT NULL DEFAULT now()
);
CREATE INDEX idx_open_calls ON int_open_call(app_id,create_time DESC);
