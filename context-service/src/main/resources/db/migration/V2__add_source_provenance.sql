ALTER TABLE source_sync_states
    ADD COLUMN resource_url varchar(500) NULL,
    ADD COLUMN license      varchar(100) NULL,
    ADD COLUMN attribution  varchar(200) NULL,
    ADD COLUMN etag         varchar(255) NULL,
    ADD COLUMN published_at timestamptz  NULL;
