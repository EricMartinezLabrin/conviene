CREATE TABLE market.ingest_metrics (
 bucket timestamptz PRIMARY KEY, accepted bigint NOT NULL, duplicates bigint NOT NULL,
 batches bigint NOT NULL, duration_ms bigint NOT NULL
);
