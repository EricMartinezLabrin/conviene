CREATE INDEX events_sampling ON market.events(contributor,region_id,platform,local_day,(md5(event_id::text)));
