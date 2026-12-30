
package com.staywise.proximity_service.service;

import com.staywise.proximity_service.dto.PropertyCandidateDto;
import com.staywise.proximity_service.dto.TransportRequestDto;
import com.staywise.proximity_service.dto.TransportResponseDto;
import com.staywise.proximity_service.repository.NearByAmenityProjection;
import com.staywise.proximity_service.repository.PropertyAmenityRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransportServiceImpl implements TransportService {

    private static final double MAX_DISTANCE_METERS = 5000.0;

    private final PropertyAmenityRepository propertyAmenityRepository;

    @Override
    public List<TransportResponseDto> calculateTransportDetails(
            List<PropertyCandidateDto> candidates,
            TransportRequestDto request) {

        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }

        long startTime = System.nanoTime();

        // 1. Extract unique candidate property IDs
        List<Long> propertyIds = candidates.stream()
                .map(PropertyCandidateDto::propertyId)
                .distinct()
                .toList();

        // 2. Fetch all nearby amenities using one JOIN query
        List<NearByAmenityProjection> nearbyAmenities =
                propertyAmenityRepository
                        .findNearbyAmenitiesForProperties(
                                propertyIds,
                                MAX_DISTANCE_METERS
                        );

        // 3. Map query results to the existing response DTO
        List<TransportResponseDto> response = nearbyAmenities.stream()
                .map(amenity -> new TransportResponseDto(
                        amenity.getPropertyId(),
                        amenity.getCategoryId(),
                        amenity.getCategoryName(),
                        amenity.getDistanceMeters()
                ))
                .toList();

        long elapsedMs =
                (System.nanoTime() - startTime) / 1_000_000;

        log.info(
                "Nearby amenity query and mapping time: {} ms, " +
                        "candidate properties: {}, amenities returned: {}",
                elapsedMs,
                propertyIds.size(),
                response.size()
        );

        return response;
    }
}
