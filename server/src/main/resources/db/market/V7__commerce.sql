CREATE TABLE market.staff (
    subject varchar(200) PRIMARY KEY,
    role varchar(20) NOT NULL CHECK (role IN ('LEADER','SELLER')),
    country varchar(2) NOT NULL CHECK (country IN ('MX','CL')),
    parent varchar(200) NOT NULL,
    active boolean NOT NULL DEFAULT true,
    name varchar(120) NOT NULL,
    CHECK (subject <> parent)
);
CREATE INDEX staff_parent ON market.staff(parent);
CREATE TABLE market.customers (
    id uuid PRIMARY KEY,
    subject varchar(200) NOT NULL,
    name varchar(120) NOT NULL,
    email varchar(254) NOT NULL DEFAULT '',
    phone varchar(40) NOT NULL DEFAULT '',
    country varchar(2) NOT NULL CHECK (country IN ('MX','CL')),
    seller varchar(200) NOT NULL,
    leader varchar(200),
    root varchar(200) NOT NULL,
    created_at bigint NOT NULL
);
CREATE INDEX customers_owner ON market.customers(seller,leader);
CREATE INDEX customers_leader ON market.customers(leader,created_at DESC);
CREATE INDEX customers_subject ON market.customers(subject);
CREATE TABLE market.sales (
    id uuid PRIMARY KEY,
    customer uuid NOT NULL REFERENCES market.customers(id),
    seller varchar(200) NOT NULL,
    leader varchar(200),
    root varchar(200) NOT NULL,
    country varchar(2) NOT NULL CHECK (country IN ('MX','CL')),
    amount numeric(18,2) NOT NULL CHECK (amount >= 0),
    currency varchar(3) NOT NULL CHECK (currency IN ('MXN','CLP')),
    method varchar(20) NOT NULL CHECK (method IN ('CASH','CARD','TRANSFER','PLATFORM','GIFT')),
    days integer NOT NULL CHECK (days BETWEEN 1 AND 3660),
    note varchar(500) NOT NULL,
    created_at bigint NOT NULL,
    starts_at bigint NOT NULL,
    expires_at bigint NOT NULL,
    voided_at bigint,
    void_reason varchar(500),
    CHECK ((method = 'GIFT' AND amount = 0) OR (method <> 'GIFT' AND amount > 0)),
    CHECK (expires_at > starts_at)
);
CREATE INDEX sales_owner_date ON market.sales(seller,leader,created_at);
CREATE INDEX sales_seller_date ON market.sales(seller,created_at DESC,id DESC);
CREATE INDEX sales_leader_date ON market.sales(leader,created_at DESC,id DESC);
CREATE INDEX sales_date ON market.sales(created_at DESC,id DESC);
CREATE INDEX sales_customer ON market.sales(customer,expires_at);
CREATE TABLE market.commerce_audit (
    id bigserial PRIMARY KEY,
    actor varchar(200) NOT NULL,
    action varchar(40) NOT NULL,
    resource varchar(200) NOT NULL,
    created_at bigint NOT NULL
);
