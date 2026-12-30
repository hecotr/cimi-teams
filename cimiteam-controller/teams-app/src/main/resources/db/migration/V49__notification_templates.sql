CREATE TABLE nt_template (
    id varchar(64) PRIMARY KEY,
    category varchar(32) NOT NULL,
    type varchar(32) NOT NULL,
    title varchar(256) NOT NULL,
    body varchar(1024) NOT NULL,
    enabled boolean NOT NULL,
    version bigint NOT NULL DEFAULT 1,
    is_delete int2 NOT NULL DEFAULT 0,
    create_by varchar(64) NOT NULL,
    create_time timestamp NOT NULL DEFAULT now(),
    update_by varchar(64) NOT NULL,
    update_time timestamp NOT NULL DEFAULT now(),
    UNIQUE(category, type)
);
