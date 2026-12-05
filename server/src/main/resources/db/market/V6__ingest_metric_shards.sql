-- Avoid serializing every contributor on one telemetry row during bursts.
ALTER TABLE market.ingest_metrics ADD COLUMN shard smallint NOT NULL DEFAULT 0;
ALTER TABLE market.ingest_metrics DROP CONSTRAINT ingest_metrics_pkey;
ALTER TABLE market.ingest_metrics ADD PRIMARY KEY(bucket,shard);
