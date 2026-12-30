package com.staywise.proximity_service.service;

import com.staywise.proximity_service.dto.AmenityDto;
import com.staywise.proximity_service.dto.NearbyAmenityDto;
import com.staywise.proximity_service.model.AmenityCategories;
import com.staywise.proximity_service.repository.AmenityCategoriesRepository;
import com.uber.h3core.H3Core;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.geo.Distance;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.geo.Point;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.Metrics;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class RedisAmenityStorageService {

    private static final long CELL_TTL_SECONDS = 86_400; // 24h
    private static final String GEO_KEY_PREFIX    = "amenity:";
    private static final String DETAIL_KEY_PREFIX  = "amenity-detail:";
    private static final String FETCHED_KEY_PREFIX = "fetched:";

    private final StringRedisTemplate redisTemplate;
    private final H3Core h3;
    private final AmenityCategoriesRepository amenityCategoriesRepository;

    @Value("${DEFAULT_GEOSPATIAL_RESOLUTION}")
    private int resolution;

    // ----------------------------------------------------------------
    // H3 cell helpers
    // ----------------------------------------------------------------

    public String getH3Cell(double latitude, double longitude) {
        return h3.geoToH3Address(latitude, longitude, resolution);
    }

    public void markCellFetched(String h3Cell) {
        String key = FETCHED_KEY_PREFIX + h3Cell;
        redisTemplate.opsForValue().set(key, "1", Duration.ofSeconds(CELL_TTL_SECONDS));
        log.info("Marked H3 cell {} as fetched (TTL 24h)", h3Cell);
    }

    public boolean isCellFetched(String h3Cell) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(FETCHED_KEY_PREFIX + h3Cell));
    }

    /**
     * Checks which of the given cells have NOT yet been marked fetched
     * and returns only the missing ones — an empty list means every
     * cell is already fetched. One EXISTS round trip per cell; the
     * coverage set is small (home cell + a handful of neighbours), so
     * this stays cheap.
     */
    public List<String> findMissingCells(List<String> cells) {
        if (cells == null || cells.isEmpty()) {
            return List.of();
        }
        List<String> missing = new ArrayList<>();
        for (String cell : cells) {
            if (!isCellFetched(cell)) {
                missing.add(cell);
            }
        }
        return missing;
    }

    /** Marks every cell in the list as fetched (single pipeline round trip). */
    public void markCellsFetched(List<String> cells) {
        if (cells == null || cells.isEmpty()) {
            return;
        }
        for (String cell : cells) {
            markCellFetched(cell);
        }
        log.info("Marked {} H3 cells as fetched (TTL 24h)", cells.size());
    }

    // ----------------------------------------------------------------
    // Store amenities into Redis
    // ----------------------------------------------------------------

    /**
     * Stores each OSM amenity under:
     *   amenity:{googlePlaceType}   — GEO index  (GEOADD / GEOSEARCH)
     *   amenity-detail:{id}         — Hash        (name, category, categoryId, lat, lon)
     *
     * Amenities with id == null are skipped.
     */
    public void storeAmenities(List<AmenityDto> amenities) {
        // googlePlaceType(lower) -> (categoryId, display name)
        Map<String, AmenityCategories> categoryLookup = buildCategoryLookup();

        int stored = 0;
        for (AmenityDto amenity : amenities) {
            if (amenity.id() == null) continue;

            String categoryKey = amenity.categoryName().toLowerCase();
            AmenityCategories category = categoryLookup.get(categoryKey);

            String member   = String.valueOf(amenity.id());
            String geoKey  = GEO_KEY_PREFIX + categoryKey;
            Point point    = new Point(amenity.longitude(), amenity.latitude());

            redisTemplate.opsForGeo().add(geoKey, point, member);

            String detailKey = DETAIL_KEY_PREFIX + amenity.id();
            redisTemplate.opsForHash().put(detailKey, "name",       amenity.amenityName());
            redisTemplate.opsForHash().put(detailKey, "category",
                    category != null ? category.getCategoryName() : amenity.categoryName());
            redisTemplate.opsForHash().put(detailKey, "categoryId",
                    category != null ? String.valueOf(category.getCategoryId()) : "");
            redisTemplate.opsForHash().put(detailKey, "latitude",   String.valueOf(amenity.latitude()));
            redisTemplate.opsForHash().put(detailKey, "longitude",  String.valueOf(amenity.longitude()));

            stored++;
        }
        log.info("Stored {} amenities to Redis", stored);
    }

    /** Maps googlePlaceType(lowercase) -> AmenityCategories for all rows. */
    private Map<String, AmenityCategories> buildCategoryLookup() {
        Map<String, AmenityCategories> lookup = new HashMap<>();
        for (AmenityCategories c : amenityCategoriesRepository.findAll()) {
            if (c.getGooglePlaceType() != null) {
                lookup.put(c.getGooglePlaceType().toLowerCase(), c);
            }
        }
        return lookup;
    }

    // ----------------------------------------------------------------
    // Find amenities within radius of a point
    // ----------------------------------------------------------------

    /** Searches all stored categories within radiusMeters of the point. */
    public List<NearbyAmenityDto> findByRadius(double latitude, double longitude, int radiusMeters) {
        log.info("Redis GEOSEARCH key: {}", GEO_KEY_PREFIX  );
        log.info("Redis host: localhost, port: 6379");
        return findByRadius(latitude, longitude, radiusMeters, null);
    }

    /**
     * Searches within [radiusMeters] of the point.  Distances are computed
     * by Redis (GEOSEARCH), not Haversine.
     *
     * @param categoryFilter optional list of category names / google place
     *                       types to restrict the search to; null = all.
     */
    public List<NearbyAmenityDto> findByRadius(
            double latitude,
            double longitude,
            int radiusMeters,
            List<String> categoryFilter) {

        Set<String> categoryKeys;
        if (categoryFilter == null || categoryFilter.isEmpty()) {
            categoryKeys = buildCategoryLookup().keySet();
        } else {
            // Accept either the display name (PHARMACY) or the place type (pharmacy)
            Map<String, AmenityCategories> lookup = buildCategoryLookup();
            Set<String> matchedKeys = new java.util.HashSet<>();
            for (String requested : categoryFilter) {
                String norm = requested.trim().toLowerCase();
                if (lookup.containsKey(norm)) {
                    matchedKeys.add(norm);
                } else {
                    // maybe they passed the display name — find the matching row
                    lookup.values().stream()
                            .filter(c -> c.getCategoryName() != null
                                    && c.getCategoryName().equalsIgnoreCase(requested.trim()))
                            .forEach(c -> matchedKeys.add(c.getGooglePlaceType().toLowerCase()));
                }
            }
            categoryKeys = matchedKeys;
        }

        log.debug("Searching {} category keys within {}m of ({}, {})",
                categoryKeys.size(), radiusMeters, latitude, longitude);

        List<NearbyAmenityDto> results = new ArrayList<>();

        for (String catKey : categoryKeys) {
            String geoKey = GEO_KEY_PREFIX + catKey;

            GeoResults<RedisGeoCommands.GeoLocation<String>> geoResults = redisTemplate.opsForGeo().search(
                            geoKey,
                            GeoReference.fromCoordinate(longitude, latitude),
                            new Distance(radiusMeters, Metrics.METERS),
                            RedisGeoCommands.GeoSearchCommandArgs
                                    .newGeoSearchArgs()
                                    .includeDistance()
                                    .sortAscending()
                    );

            if (geoResults == null || geoResults.getContent().isEmpty()) {
                continue;
            }

            for (GeoResult<RedisGeoCommands.GeoLocation<String>> geoResult : geoResults.getContent()) {
                String member = geoResult.getContent().getName();   // provider-agnostic id
                long amenityId = Long.parseLong(member);
                double distM   = geoResult.getDistance().getValue();

                Map<Object, Object> details =
                        redisTemplate.opsForHash().entries(DETAIL_KEY_PREFIX + amenityId);

                String name = strOrDefault(details, "name", "Unknown");
                String category = strOrDefault(details, "category", "UNKNOWN");
                Long categoryId = parseLong(details, "categoryId");
                Double lat = parseDouble(details, "latitude");
                Double lon = parseDouble(details, "longitude");

                results.add(new NearbyAmenityDto(amenityId, name, categoryId, category, lat, lon, distM));
            }
        }

        log.info("findByRadius ({}, {}) r={}m → {} amenities",
                latitude, longitude, radiusMeters, results.size());
        return results;
    }

    private String strOrDefault(Map<Object, Object> hash, String field, String fallback) {
        Object v = hash.get(field);
        return v != null ? v.toString() : fallback;
    }

    private Double parseDouble(Map<Object, Object> hash, String field) {
        Object v = hash.get(field);
        return v != null ? Double.parseDouble(v.toString()) : null;
    }

    private Long parseLong(Map<Object, Object> hash, String field) {
        Object v = hash.get(field);
        if (v == null) return null;
        String s = v.toString().trim();
        return s.isEmpty() ? null : Long.parseLong(s);
    }
}
