-- Each attachment remembers the report it came with, so that it can move with it (issue #117, ADR-25).
-- Until now every incident had only its original report, so the existing attachments belong to it.

ALTER TABLE attachments ADD COLUMN report_id uuid;
ALTER TABLE attachments ADD CONSTRAINT fk_attachments_report FOREIGN KEY (report_id) REFERENCES reports (id);

UPDATE attachments a
SET report_id = r.id
FROM reports r
WHERE r.incident_id = a.incident_id
  AND r.link_type = 'ORIGINAL'
  AND a.report_id IS NULL;
