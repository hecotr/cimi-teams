#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 -U postgres -d teams <<'SQL'
\getenv secret TEAM_PASSWORD
CREATE ROLE teams LOGIN PASSWORD :'secret';
ALTER DATABASE teams OWNER TO teams;
SQL
