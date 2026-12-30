package com.staywise.proximity_service.service;

import com.staywise.common.dto.dto.ProximityAmenityResponse;
import com.staywise.common.dto.dto.PropertyEventDto;
import com.staywise.common.dto.dto.ProximityRequestDto;
import com.staywise.proximity_service.dto.AmenityDto;
import com.staywise.proximity_service.dto.NearbyAmenityDto;
import com.staywise.proximity_service.service.geoSpatialIndex.H3CoverageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AmenityOrchestratorService {

    /** Search radius in metres; the request DTO carries no per-property radius. */
    @Value("${AMENITY_SEARCH_RADIUS_M:3000}")
    private int radiusMeters;

    private final AmenityProviderRouter amenityProviderRouter;
    private final RedisAmenityStorageService redisAmenityStorageService;
    private final H3CoverageService h3CoverageService;

    /**
     * For each requested property:
     *   1. Compute its H3 cell.
     *   2. Cache check — if the cell isn't marked fetched, call the provider
     *      (OSM auto-stores to Redis), then mark the cell fetched.
     *   3. Radius-search Redis (GEOSEARCH, distances computed by Redis),
     *      filtered by the requested categories.
     *   4. Assemble a ProximityAmenityResponse per amenity.
     */
    public List<ProximityAmenityResponse> getAmenities(ProximityRequestDto requestDto) {

        List<String> categoryFilter = requestDto.amenities();

        List<ProximityAmenityResponse> responses = new ArrayList<>();

        for (PropertyEventDto property : requestDto.properties()) {
            responses.addAll(processProperty(property, categoryFilter));
        }

        log.info("amenities-fetch completed → properties={}, totalAmenities={}",
                requestDto.properties().size(), responses.size());
        return responses;
    }

    private List<ProximityAmenityResponse> processProperty(
            PropertyEventDto property, List<String> categoryFilter) {

        double lat = property.latitude();
        double lng = property.longitude();

        // Home cell + all neighbouring cells whose hexagons intersect the
        // search-radius polygon around this point.
        List<String> coverageCells;
        try {
            coverageCells = h3CoverageService.findCoverageCells(lat, lng);
        } catch (Exception e) {
            log.warn("H3 coverage lookup failed for property {} — falling back to home cell only",
                    property.propertyId(), e);
            coverageCells = List.of(redisAmenityStorageService.getH3Cell(lat, lng));
        }
        log.info("Property {} → coverage cells {}", property.propertyId(), coverageCells);

        List<String> missingCells = redisAmenityStorageService.findMissingCells(coverageCells);
        String homeCell = redisAmenityStorageService.getH3Cell(lat, lng);
        List<String> fetchedCells = coverageCells.stream()
                .filter(c -> !missingCells.contains(c))
                .toList();
        log.info("Property {} → home cell={}, fetched cells={}, missing (unfetched) cells={}",
                property.propertyId(), homeCell, fetchedCells, missingCells);

        if (!missingCells.isEmpty()) {
            log.info("CACHE MISS for {} of {} cells — fetching via provider (stores to Redis)",
                    missingCells.size(), coverageCells.size());
            List<?> fetched = amenityProviderRouter.fetch(property, radiusMeters);
            log.info("Provider returned {} amenities for property {}", fetched.size(), property.propertyId());

            // Store fetched amenities to Redis so they are available for radius search.
            // This is essential for Google provider (returns null ids — storeAmenities
            // skips those, but may still add category entries).  Without an explicit
            // store call, a Google-won fetch would leave Redis empty while cells stay
            // marked fetched, causing permanent cache hits with zero results.
            redisAmenityStorageService.storeAmenities((List<AmenityDto>) fetched);

            // After successful provider fetch and Redis storage, mark ALL coverage cells
            // as fetched — including cells with zero amenities. The provider has already
            // fetched data for the entire requested coverage area, so all cells should
            // be treated as successfully covered. This prevents permanent cache misses
            // on subsequent requests for cells that legitimately contain zero amenities.
            redisAmenityStorageService.markCellsFetched(coverageCells);
            log.info("Marked all {} coverage cells as fetched (including cells with 0 amenities)",
                    coverageCells.size());
        } else {
            log.info("CACHE HIT for all {} coverage cells", coverageCells.size());
        }

        List<NearbyAmenityDto> nearby =
                redisAmenityStorageService.findByRadius(lat, lng, radiusMeters, categoryFilter);

        List<ProximityAmenityResponse> propertyResponses = new ArrayList<>();
        for (NearbyAmenityDto a : nearby) {
            propertyResponses.add(new ProximityAmenityResponse(
                    property.propertyId(),
                    a.categoryId(),
                    a.categoryName(),
                    a.amenityId(),
                    a.amenityName(),
                    a.latitude(),
                    a.longitude(),
                    a.distanceMeters() / 1000.0
            ));
        }
        return propertyResponses;
    }

}
