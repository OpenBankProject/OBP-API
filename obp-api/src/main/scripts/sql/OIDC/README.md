# OIDC views: only for an OBP-OIDC that reads the database

OBP-API does not create these views. OBP-OIDC checks users and clients through OBP-API's endpoints by default (USE_VERIFY_ENDPOINTS=true), and the OBP Keycloak provider always does, so neither needs them.

Use these scripts only for an OBP-OIDC that still reads the database (USE_VERIFY_ENDPOINTS=false). They create the views and the database roles, and grant the roles access. OBP-API leaves views that a database already has as they are.

    This assumes the use of PostgreSQL as the main DB for OBP API. A minimal example script for MS SQL Server is included.

# TLDR;

# For read access to Users (e.g. Keycloak)

cd /sql/OIDC/

psql

\i give_read_access_to_users.sql

# For read access to Clients. (e.g. OBP-OIDC)

cd /sql/OIDC/

psql

\i give_read_access_to_clients.sql

# For admin access to Clients / Consumers (e.g. OBP-OIDC)

cd /sql/OIDC/

psql

\i give_admin_access_to_consumers.sql

# Postgres Notes

For those of us that don't use postgres every day:

1. You will need to have access to a postgres user that can create roles and views etc.
2. You will probably want that postgres user to have easy access to your file system so you can run this script and tweak it if need be.

That means.

1. You probably want to have a postgres user with the same name as your linux or mac username.

So:

```bash
sudo -u postgres psql
```

```sql
CREATE ROLE <YOURLINUXUSERNAME> WITH LOGIN SUPERUSER CREATEDB CREATEROLE;
```

This step is not required but

```sql
CREATE DATABASE <YOURLINUXUSERNAME> OWNER <YOURLINUXUSERNAME>;
```

now quit with `\q`

now when you:

```bash
psql
```

you will be logged in and have access to your normal home directory.

now connect to the OBP database you want e.g.:

```sql
\c sandbox
```

now run the script from within the psql shell:

```sql
\i ~/Documents/workspace_2024/OBP-API-C/OBP-API/obp-api/src/main/scripts/sql/create_oidc_user_and_views.sql
```

or you can cd to the sql directory first and make use of relative paths.

```bash
cd ~/Documents/workspace_2024/OBP-API-C/OBP-API/obp-api/src/main/scripts/sql/OIDC

psql
```

```sql
\i ./give_read_access_to_users.sql
```

or run it from the linux terminal specifying the database

```bash
psql -d sandbox -f ~/Documents/workspace_2024/OBP-API-C/OBP-API/obp-api/src/main/scripts/sql/create_oidc_user_and_views.sql
```

either way, check the output of the script carefully.
