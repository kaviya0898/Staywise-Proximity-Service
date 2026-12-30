package com.staywise.proximity_service.service;

import com.staywise.common.dto.dto.ProximitySearchRequestDto;
import com.staywise.proximity_service.dto.NearByPropertiesResponse;
import com.staywise.proximity_service.service.spatialSearchServiceImpl.MySqlHaversineSearch;
import com.staywise.proximity_service.service.spatialSearchServiceImpl.RedisGeoSpatialSearch;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Primary
public class ProximitySearchManager implements SpatialSearchService {

    private final RedisGeoSpatialSearch redisSearch;
    private final MySqlHaversineSearch mysqlSearch;

    @Override
    @CircuitBreaker(name = "redisGeoSearch", fallbackMethod = "fallbackToMySql")
    public List<NearByPropertiesResponse> searchNearByProperties(ProximitySearchRequestDto proximitySearchRequestDto) {
        log.debug("Initiating proximity search via Redis for coordinates: ({}, {})",
                proximitySearchRequestDto.latitude(), proximitySearchRequestDto.longitude());

        List<NearByPropertiesResponse> result = redisSearch.searchNearByProperties(proximitySearchRequestDto);

        // Redis is UP, but cache miss / no properties found in specified radius
        if (result == null || result.isEmpty()) {
            log.info("Redis cache miss. Delegating proximity search to MySQL Haversine.");
            result = mysqlSearch.searchNearByProperties(proximitySearchRequestDto);

            // POPULATE REDIS: After MySQL fetch, store results in Redis for future requests
            if (result != null && !result.isEmpty()) {
                log.info("Populating Redis cache with {} properties from MySQL", result.size());

            }
        }

        return result != null ? result : Collections.emptyList();
    }

    public List<NearByPropertiesResponse> fallbackToMySql(ProximitySearchRequestDto request, Throwable throwable) {

        log.warn("Redis failed. Falling back to MySQL. Reason: {}", throwable.getMessage());

        List<NearByPropertiesResponse> result = mysqlSearch.searchNearByProperties(request);



        return result != null ? result : Collections.emptyList();
    }
}