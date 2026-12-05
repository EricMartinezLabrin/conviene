CREATE SCHEMA IF NOT EXISTS market;
CREATE TABLE market.regions (
 id text PRIMARY KEY, country text NOT NULL CHECK(country IN ('MX','CL')),
 name text NOT NULL, time_zone text NOT NULL
);
CREATE TABLE market.consent (
 contributor text PRIMARY KEY, enabled boolean NOT NULL DEFAULT false,
 version uuid NOT NULL, region_id text REFERENCES market.regions(id), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE market.policy (id integer PRIMARY KEY CHECK(id=1), payload jsonb NOT NULL, revision bigint NOT NULL DEFAULT 1);
CREATE TABLE market.references (
 id uuid PRIMARY KEY, country text NOT NULL, platform text NOT NULL, metric text NOT NULL,
 payload jsonb NOT NULL, updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE market.events (
 observed_day date NOT NULL, observed_at timestamptz NOT NULL,
 contributor text NOT NULL, event_id uuid NOT NULL, revision bigint NOT NULL,
 region_id text NOT NULL REFERENCES market.regions(id), country text NOT NULL,
 platform text NOT NULL, service text NOT NULL, basis text NOT NULL, state text NOT NULL,
 local_day date NOT NULL, local_hour smallint NOT NULL, local_weekday smallint NOT NULL, payload jsonb NOT NULL,
 PRIMARY KEY(observed_day,contributor,event_id)
) PARTITION BY RANGE(observed_day);
CREATE INDEX events_cohort ON market.events(region_id,platform,basis,observed_day);
CREATE INDEX events_contributor ON market.events(contributor,observed_day);
CREATE TABLE market.event_keys (
 contributor text NOT NULL, event_id uuid NOT NULL, observed_day date NOT NULL,
 observed_at timestamptz NOT NULL, revision bigint NOT NULL, payload_hash text NOT NULL,
 PRIMARY KEY(contributor,event_id)
);
CREATE INDEX event_keys_day ON market.event_keys(observed_day);
CREATE TABLE market.dirty_hours (bucket timestamptz PRIMARY KEY);
CREATE TABLE market.aggregates (
 grain text NOT NULL CHECK(grain IN ('HOUR','DAY','MONTH')),
 bucket timestamptz NOT NULL, bucket_day date NOT NULL, region_id text NOT NULL,
 country text NOT NULL, platform text NOT NULL, service text NOT NULL, basis text NOT NULL,
 state text NOT NULL, metric text NOT NULL, local_hour smallint NOT NULL, local_weekday smallint NOT NULL,
 valid_count bigint NOT NULL, excluded_count bigint NOT NULL, sum_ratios numeric NOT NULL,
 sum_fares numeric NOT NULL, sum_denominator numeric NOT NULL,
 histogram jsonb NOT NULL, contributors jsonb NOT NULL, updated_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(grain,bucket_day,bucket,region_id,platform,service,basis,state,metric,local_hour,local_weekday)
) PARTITION BY LIST(grain);
CREATE TABLE market.aggregate_hour PARTITION OF market.aggregates FOR VALUES IN ('HOUR') PARTITION BY RANGE(bucket_day);
CREATE TABLE market.aggregate_day PARTITION OF market.aggregates FOR VALUES IN ('DAY') PARTITION BY RANGE(bucket_day);
CREATE TABLE market.aggregate_month PARTITION OF market.aggregates FOR VALUES IN ('MONTH') PARTITION BY RANGE(bucket_day);
CREATE INDEX aggregates_lookup ON market.aggregates(grain,country,platform,basis,metric,bucket_day,region_id);
CREATE TABLE market.jobs (
 name text PRIMARY KEY, last_success timestamptz, last_failure timestamptz,
 error_code text, duration_ms bigint, pending bigint NOT NULL DEFAULT 0
);
CREATE TABLE market.audit (
 id bigserial PRIMARY KEY, actor text NOT NULL, action text NOT NULL,
 resource text NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_date ON market.audit(created_at);
