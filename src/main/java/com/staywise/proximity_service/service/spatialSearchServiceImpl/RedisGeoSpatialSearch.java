package com.staywise.proximity_service.service.spatialSearchServiceImpl;

import com.staywise.common.dto.dto.ProximityPropertyDto;
import com.staywise.common.dto.dto.ProximitySearchRequestDto;
import com.staywise.proximity_service.dto.NearByPropertiesResponse;
import com.staywise.proximity_service.service.SpatialSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.data.redis.domain.geo.Metrics;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Service
@Slf4j
public class RedisGeoSpatialSearch implements SpatialSearchService {

    @Value("${PROPERTY_GEO_KEY}")
    private String propertyGeoKey;

    @Value("${DEFAULT_PROXIMITY_DISTANCE}")
    private double defaultDistance;

    private final RedisTemplate<String,String> redisTemplate;

    @Override
    public List<NearByPropertiesResponse> searchNearByProperties(ProximitySearchRequestDto proximitySearchRequestDto) {

        double preferredDistance= proximitySearchRequestDto.searchRadius()!=null? proximitySearchRequestDto.searchRadius() : defaultDistance;
        GeoResults<RedisGeoCommands.GeoLocation<String>> results=redisTemplate.opsForGeo().search(
                propertyGeoKey,
                GeoReference.fromCoordinate(proximitySearchRequestDto.longitude(),
                        proximitySearchRequestDto.latitude()),
                new Distance(preferredDistance, Metrics.KILOMETERS),
                RedisGeoCommands.GeoSearchCommandArgs
                        .newGeoSearchArgs()
                        .includeDistance()
                        .sortAscending()
        );
        if (results == null || results.getContent().isEmpty()) {
            return Collections.emptyList();
        }
        return results.getContent()
                .stream()
                .map(this::mapToNearbyProperty)
                .collect(Collectors.toList());
    }

    private NearByPropertiesResponse mapToNearbyProperty(GeoResult<RedisGeoCommands.GeoLocation<String>> result) {

        String member = result.getContent().getName();

        Long propertyId = Long.parseLong(
                member.replace("property:", "")
        );

        return NearByPropertiesResponse.builder()
                .propertyId(propertyId)
                .distanceInMeters(result.getDistance().getValue())
                .build();
    }
}
