
package com.staywise.proximity_service.controller;

import com.staywise.common.dto.dto.AddressLocationDto;
import com.staywise.proximity_service.dto.AmenityDto;
import com.staywise.proximity_service.dto.NearbyAmenityDto;
import com.staywise.proximity_service.service.OsmPlacesProvider;
import com.staywise.proximity_service.service.RedisAmenityStorageService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("/v1/proximity/test")
public class TestController {

    private final OsmPlacesProvider osmPlacesProvider;
    private final RedisAmenityStorageService redisAmenityStorageService;

    @PostMapping("/amenities")
    public List<AmenityDto> fetchOsmAmenities(
            @RequestBody AddressLocationDto addressLocationDto,
            @RequestParam(defaultValue = "3000") int radius
    ) {

        return osmPlacesProvider.fetchPlaces(
                addressLocationDto,
                radius
        );
    }

    /**
     * Fetch OSM amenities and persist them into Redis (GEOADD + HSET).
     * Body: { "latitude": 13.0827, "longitude": 80.2707 }
     * Returns: count stored, so you can confirm before running /store/check.
     */
    @PostMapping("/amenities/store")
    public Map<String, Object> fetchAndStoreOsmAmenities(
            @RequestBody AddressLocationDto addressLocationDto,
            @RequestParam(defaultValue = "3000") int radius
    ) {

        List<AmenityDto> fetched =
                osmPlacesProvider.fetchPlaces(addressLocationDto, radius);

        redisAmenityStorageService.storeAmenities(fetched);

        long storedCount = fetched.stream().filter(a -> a.id() != null).count();

        log.info("Store test: fetched={}, stored to Redis={}",
                fetched.size(), storedCount);

        return Map.of(
                "fetched", fetched.size(),
                "stored", storedCount
        );
    }

    /**
     * Search Redis for amenities within radius of the given point.
     * Distances are computed by Redis (GEOSEARCH), not Haversine.
     * Body: { "latitude": 13.0827, "longitude": 80.2707 }
     */
    @PostMapping("/amenities/nearby")
    public List<NearbyAmenityDto> findAmenitiesNearby(
            @RequestBody AddressLocationDto addressLocationDto,
            @RequestParam(defaultValue = "3000") int radius
    ) {

        return redisAmenityStorageService.findByRadius(
                addressLocationDto.latitude(),
                addressLocationDto.longitude(),
                radius
        );
    }
}
