package com.staywise.proximity_service.service.spatialSearchServiceImpl;

import com.staywise.common.dto.dto.ProximityPropertyDto;
import com.staywise.common.dto.dto.ProximitySearchRequestDto;
import com.staywise.proximity_service.dto.NearByPropertiesResponse;
import com.staywise.proximity_service.repository.NearByPropertyProjection;
import com.staywise.proximity_service.repository.PropertyLocationRepository;
import com.staywise.proximity_service.service.SpatialSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class MySqlHaversineSearch implements SpatialSearchService {

    private final RedisTemplate<String, Object> redisTemplate;

    @Value("${PROPERTY_GEO_KEY}")
    private String propertyGeoKey;

    @Value("${DEFAULT_PROXIMITY_DISTANCE}")
    private double defaultDistance;

    private final PropertyLocationRepository propertyLocationRepository;

    @Override
    public List<NearByPropertiesResponse> searchNearByProperties(ProximitySearchRequestDto proximitySearchRequestDto) {

        double preferredDistance = proximitySearchRequestDto.searchRadius() != null ? proximitySearchRequestDto.searchRadius() : defaultDistance;
        List<NearByPropertyProjection> results = propertyLocationRepository.findNearByProperties(proximitySearchRequestDto.latitude(), proximitySearchRequestDto.longitude(), preferredDistance);

        if (results != null && !results.isEmpty()) {
            log.info("Populating Redis cache with {} properties from MySQL", results.size());
            results.forEach(result -> {
                redisTemplate.opsForGeo().add(
                        propertyGeoKey,
                        new Point(result.getLongitude(), result.getLatitude()),
                        result.getPropertyId()
                );
            });
        }

        return results.stream()
                .map(result -> NearByPropertiesResponse.builder()
                        .propertyId(result.getPropertyId())
                        .distanceInMeters(result.getDistanceMeters()).build())
                .collect(Collectors.toList());
    }
}