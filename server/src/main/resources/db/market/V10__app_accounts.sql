-- A directory account is not proof that the person uses the Android app.
ALTER TABLE market.registered_accounts ADD COLUMN app_registered_at bigint;
CREATE INDEX registered_accounts_email ON market.registered_accounts(lower(email));
CREATE INDEX customers_email ON market.customers(lower(email));
CREATE INDEX sales_country_date ON market.sales(country,created_at);
-- Leave historical activity unknown; the next authenticated app profile sync confirms it.
