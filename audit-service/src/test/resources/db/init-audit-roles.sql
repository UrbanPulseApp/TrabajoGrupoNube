-- Database roles of the audit service (ADR-36). Runs once, as the container superuser,
-- connected to the urbanpulse_audit database.
--   audit_owner: owns the database and the public schema; the migrations run as this role.
--   audit_app:   runtime role of the service; table privileges (INSERT/SELECT only on
--                audit_events) are granted by the migrations, not here.
-- TEST PASSWORDS ONLY. Proposal for the init.sql of #109, where the passwords must come
-- from environment variables instead of being written in the file.

CREATE ROLE audit_owner WITH LOGIN PASSWORD 'audit_owner_test';
CREATE ROLE audit_app WITH LOGIN PASSWORD 'audit_app_test';

ALTER DATABASE urbanpulse_audit OWNER TO audit_owner;
ALTER SCHEMA public OWNER TO audit_owner;

GRANT CONNECT ON DATABASE urbanpulse_audit TO audit_app;
GRANT USAGE ON SCHEMA public TO audit_app;
