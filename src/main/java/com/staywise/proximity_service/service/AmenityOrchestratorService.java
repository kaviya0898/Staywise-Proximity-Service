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

            // Mark only those coverage cells that actually have amenities stored.
            // We determine this by checking which cells intersect the property's
            // 3km search circle — the same logic used to select required cells.
            // For the MVP we conservatively mark all coverage cells as fetched only
            // when the stored count is > 0; if storage returned 0 amenities we leave
            // the cells unfetched so the next request will retry.
            // Mark only those coverage cells that actually have stored amenities.
            // We check each cell by converting the amenity's coordinates to an H3
            // address at the configured resolution and comparing to the cell ID.
            // This prevents a false cache hit where a cell is marked fetched even
            // though no amenity within its hexagon was persisted — the next request
            // would otherwise skip a needed provider call.
            List<String> cellsToMark = new ArrayList<>();
            List<AmenityDto> validAmenities = new ArrayList<>();
            for (AmenityDto a : (List<AmenityDto>) fetched) {
                if (a.latitude() != null && a.longitude() != null) {
                    validAmenities.add(a);
                }
            }

            for (String cell : coverageCells) {
                // Check each coverage cell by converting each stored amenity's coords
                // to an H3 address and comparing to the cell ID.  This is the precise
                // test: an amenity "belongs" to a cell if its H3 address at the config
                // resolution matches the cell ID.
                boolean cellHasAmenity = false;
                for (AmenityDto a : validAmenities) {
                    String aAddr = redisAmenityStorageService.getH3Cell(a.latitude(), a.longitude());
                    if (aAddr.equals(cell)) {
                        cellHasAmenity = true;
                        break;
                    }
                }
                if (cellHasAmenity) cellsToMark.add(cell);
            }

            if (!cellsToMark.isEmpty()) {
                redisAmenityStorageService.markCellsFetched(cellsToMark);
                log.info("Marked {} of {} coverage cells as fetched (verified by stored amenity H3 addresses)",
                        cellsToMark.size(), coverageCells.size());
            } else {
                log.info("Did NOT mark any coverage cells as fetched — no stored amenities "
                        + "fall within any coverage cell hexagons, next request will retry provider");
            }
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
