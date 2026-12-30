package com.staywise.proximity_service.service;

import com.staywise.common.dto.dto.PropertyEventDto;
import com.staywise.proximity_service.dto.AmenityDto;
import com.staywise.proximity_service.dto.NearbyAmenityDto;
import com.staywise.proximity_service.repository.PropertyLocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AmenityService {

    private final AmenityProviderRouter amenityProviderRouter;
    private final PropertyLocationRepository propertyLocationRepository;
    private final RedisAmenityStorageService redisAmenityStorageService;

    // =========================================================
    // GET AMENITIES — Redis-driven flow
    //
    // 1. Compute H3 cell for property location
    // 2. Cache check: fetched:{h3cell} in Redis?
    //    - MISS → call provider, store to Redis, mark cell fetched
    //    - HIT  → skip provider call
    // 3. GEOSEARCH each category → return results with Redis-computed distances
    // =========================================================

    public List<NearbyAmenityDto> getAmenities(PropertyEventDto propertyEventDto, int radius) {

        log.info("getAmenities START -> propertyId={}, radius={}m",
                propertyEventDto.propertyId(), radius);

        double lat = propertyEventDto.latitude();
        double lng = propertyEventDto.longitude();

        String h3Cell = redisAmenityStorageService.getH3Cell(lat, lng);
        log.info("Property H3 cell -> {}", h3Cell);

        if (!redisAmenityStorageService.isCellFetched(h3Cell)) {
            log.info("CACHE MISS for H3 cell {} — calling provider", h3Cell);

            List<AmenityDto> fetched = amenityProviderRouter.fetch(propertyEventDto, radius);
            log.info("Provider returned {} amenities", fetched.size());

            // Persist to Redis (geo index + detail hash)
            redisAmenityStorageService.storeAmenities(fetched);

            // Mark this H3 cell as fetched (24h TTL)
            redisAmenityStorageService.markCellFetched(h3Cell);
        } else {
            log.info("CACHE HIT for H3 cell {}", h3Cell);
        }

        // Always read from Redis geo index — distances computed by Redis
        List<NearbyAmenityDto> result =
                redisAmenityStorageService.findByRadius(lat, lng, radius);

        propertyLocationRepository.upsertPropertyLocation(
                propertyEventDto.propertyId(), lat, lng);

        log.info("getAmenities END -> propertyId={}, result={}",
                propertyEventDto.propertyId(), result.size());
        return result;
    }
}