-- 1. Drop the existing spatial index
DROP INDEX idx_property_locations_location
ON property_locations;

-- 2. Assign SRID 4326 to existing coordinates
UPDATE property_locations
SET location = ST_SRID(location, 4326)
WHERE ST_SRID(location) = 0;

-- 3. Restrict the column to SRID 4326
ALTER TABLE property_locations
MODIFY location POINT NOT NULL SRID 4326;

-- 4. Recreate the spatial index
CREATE SPATIAL INDEX idx_property_locations_location
ON property_locations(location);