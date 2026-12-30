
ALTER TABLE amenities
ADD COLUMN geohash VARCHAR(12) NULL;

CREATE INDEX idx_amenities_geohash
ON amenities(geohash);
