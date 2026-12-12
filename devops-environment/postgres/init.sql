-- ==============================================================================
-- Modern POS - PostgreSQL Initialization Script
-- Aligned with:
--   - pos-system-backend/src/main/resources/application.yml (db: pos_db, user: sintheng)
--   - pos-system-backend/.env.example                       (db: pos_db, user: theng)
--   - devops-environment/.env                               (db: pos_db, user: sintheng)
--
-- Note: Tables and seed data are created and managed by Flyway migrations in
-- pos-system-backend on startup:
--   - V1__init_pos_schema.sql
--   - V2__seed_default_employees.sql
-- ==============================================================================

-- 1. Enable required extensions
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- 2. Create application roles if they do not already exist
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = 'sintheng') THEN
        CREATE ROLE sintheng WITH LOGIN PASSWORD '161616';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = 'theng') THEN
        CREATE ROLE theng WITH LOGIN PASSWORD '161616';
    END IF;
END
$$;

-- 3. Grant database-level privileges on pos_db
GRANT CONNECT, CREATE, TEMPORARY ON DATABASE pos_db TO sintheng;
GRANT CONNECT, CREATE, TEMPORARY ON DATABASE pos_db TO theng;
GRANT ALL PRIVILEGES ON DATABASE pos_db TO sintheng;
GRANT ALL PRIVILEGES ON DATABASE pos_db TO theng;

-- 4. Grant schema-level privileges on public (required for PostgreSQL 15+ and Flyway)
GRANT USAGE, CREATE ON SCHEMA public TO sintheng;
GRANT USAGE, CREATE ON SCHEMA public TO theng;

-- 5. Grant privileges on all existing objects in public schema
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO sintheng;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO sintheng;
GRANT ALL PRIVILEGES ON ALL FUNCTIONS IN SCHEMA public TO sintheng;

GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO theng;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO theng;
GRANT ALL PRIVILEGES ON ALL FUNCTIONS IN SCHEMA public TO theng;

-- 6. Grant default privileges for future tables/sequences/functions created by Flyway
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT ALL PRIVILEGES ON TABLES TO sintheng, theng;

ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT ALL PRIVILEGES ON SEQUENCES TO sintheng, theng;

ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT ALL PRIVILEGES ON FUNCTIONS TO sintheng, theng;
