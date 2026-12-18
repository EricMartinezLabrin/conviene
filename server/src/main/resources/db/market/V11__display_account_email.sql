-- Display-only contact. The existing email column remains a verified identity lookup.
ALTER TABLE market.registered_accounts ADD COLUMN display_email varchar(254) NOT NULL DEFAULT '';
