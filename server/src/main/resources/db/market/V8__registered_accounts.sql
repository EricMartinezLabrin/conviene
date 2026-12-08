CREATE TABLE market.registered_accounts (
    subject varchar(200) PRIMARY KEY,
    name varchar(120) NOT NULL DEFAULT '',
    email varchar(254) NOT NULL DEFAULT '',
    country varchar(2) CHECK (country IN ('MX','CL')),
    created_at bigint NOT NULL,
    synced_at bigint NOT NULL DEFAULT 0
);
CREATE INDEX registered_accounts_country ON market.registered_accounts(country, created_at DESC, subject);
