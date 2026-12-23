CREATE TABLE market.push_installations (
    id UUID PRIMARY KEY,
    subject TEXT NOT NULL,
    token TEXT NOT NULL UNIQUE,
    updated_at BIGINT NOT NULL
);
CREATE INDEX push_installations_subject ON market.push_installations(subject);

CREATE TABLE market.push_campaigns (
    id UUID PRIMARY KEY,
    actor TEXT NOT NULL,
    email TEXT,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    created_at BIGINT NOT NULL
);
CREATE INDEX push_campaigns_actor ON market.push_campaigns(actor,created_at DESC);

CREATE TABLE market.push_deliveries (
    campaign UUID NOT NULL REFERENCES market.push_campaigns(id),
    installation UUID NOT NULL,
    subject TEXT NOT NULL,
    token TEXT NOT NULL,
    state TEXT NOT NULL DEFAULT 'QUEUED',
    attempts INTEGER NOT NULL DEFAULT 0,
    updated_at BIGINT NOT NULL,
    next_attempt BIGINT NOT NULL,
    PRIMARY KEY(campaign,installation)
);
CREATE INDEX push_deliveries_pending ON market.push_deliveries(state,next_attempt);
