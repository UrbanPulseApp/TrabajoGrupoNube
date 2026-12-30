-- Run after seed-volume.sql, only against the disposable urbanpulse_k6 database.
-- Usage: psql -h localhost -U postgres -d urbanpulse_k6 -f seed-dashboard.sql
-- Adds what the panel indicators read and seed-volume.sql leaves empty: districts, status history,
-- assignments and incidents with several reports.
SELECT (current_database() = 'urbanpulse_k6') AS safe_to_seed \gset

\if :safe_to_seed
\set ON_ERROR_STOP on
BEGIN;
TRUNCATE TABLE status_changes, assignments, urban_contexts CASCADE;

CREATE TEMP TABLE numbered ON COMMIT DROP AS
SELECT id, created_at, row_number() OVER (ORDER BY created_at DESC, id) AS n FROM incidents;

UPDATE incidents i
SET status = CASE WHEN n % 10 = 1 THEN 'ASSIGNED' WHEN n % 10 = 2 THEN 'RESOLVED'
                  WHEN n % 10 IN (3, 4, 5) THEN 'VALIDATED' ELSE 'REPORTED' END,
    report_count = CASE WHEN n % 50 = 0 THEN 2 + n % 7 ELSE 1 END
FROM numbered WHERE numbered.id = i.id;

-- One of every 20 incidents has no known district.
INSERT INTO urban_contexts (incident_id, captured_at, district)
SELECT id, created_at,
       CASE WHEN n % 20 = 0 THEN NULL
            ELSE (ARRAY['Distrito Centro', 'Teatinos-Universidad', 'Carretera de Cádiz',
                        'Distrito Málaga Urbano'])[1 + n % 4] END
FROM numbered;

INSERT INTO status_changes (id, incident_id, previous_status, new_status, changed_at)
SELECT gen_random_uuid(), id, 'REPORTED', 'VALIDATED', created_at + (1 + n % 48) * INTERVAL '1 hour'
FROM numbered WHERE n % 10 IN (1, 2, 3, 4, 5);
INSERT INTO status_changes (id, incident_id, previous_status, new_status, changed_at)
SELECT gen_random_uuid(), id, 'IN_PROGRESS', 'RESOLVED', created_at + (50 + n % 100) * INTERVAL '1 hour'
FROM numbered WHERE n % 10 = 2;

INSERT INTO assignments (id, incident_id, department, technician_id, status, assigned_at, completed_at)
SELECT gen_random_uuid(), numbered.id, 'MOBILITY', technicians.ids[1 + n / 10 % cardinality(technicians.ids)],
       CASE WHEN n % 10 = 1 THEN 'ACTIVE' ELSE 'COMPLETED' END, created_at, NULL
FROM numbered, (SELECT array_agg(id ORDER BY email) AS ids FROM users WHERE role = 'TECHNICIAN') AS technicians
WHERE n % 10 IN (1, 2) AND technicians.ids IS NOT NULL;
COMMIT;
ANALYZE;
\echo Seeded the panel data in urbanpulse_k6.
\else
\echo Refusing to seed: use database urbanpulse_k6.
\quit 3
\endif
