CREATE TABLE market.registration_invitations (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL,
    name varchar(120) NOT NULL,
    phone varchar(40) NOT NULL DEFAULT '',
    country varchar(2) NOT NULL CHECK (country IN ('MX','CL')),
    kind varchar(20) NOT NULL CHECK (kind IN ('CUSTOMER','LEADER','SELLER')),
    actor varchar(200) NOT NULL,
    parent varchar(200) NOT NULL,
    status varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PENDING','ACCEPTED','EXPIRED','BLOCKED')),
    provider_id varchar(200),
    subject varchar(200),
    created_at bigint NOT NULL,
    expires_at bigint
);
CREATE UNIQUE INDEX registration_invitation_email_pending ON market.registration_invitations(email)
    WHERE status IN ('DRAFT','PENDING');
CREATE INDEX registration_invitation_actor ON market.registration_invitations(actor,created_at DESC);
