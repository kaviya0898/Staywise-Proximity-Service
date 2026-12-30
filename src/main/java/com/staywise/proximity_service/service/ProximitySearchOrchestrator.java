package com.staywise.proximity_service.service;

import com.staywise.common.dto.dto.ProximityPropertyDto;
import com.staywise.common.dto.dto.ProximitySearchRequestDto;
import com.staywise.proximity_service.dto.NearByPropertiesResponse;
import com.staywise.proximity_service.dto.PropertyCandidateDto;
import com.staywise.proximity_service.dto.TransportRequestDto;
import com.staywise.proximity_service.dto.TransportResponseDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
public class ProximitySearchOrchestrator {

    private final SpatialSearchService spatialSearchService;
    private final TransportService transportService;

    public List<ProximityPropertyDto> search(
            ProximitySearchRequestDto request) {

        long totalStartTime = System.currentTimeMillis();

        log.info("========== PROXIMITY SEARCH STARTED ==========");
        log.info("Destination latitude: {}", request.latitude());
        log.info("Destination longitude: {}", request.longitude());

        // Step 1: Search nearby properties
        long searchStartTime = System.currentTimeMillis();

        List<NearByPropertiesResponse> nearbyProperties =
                spatialSearchService.searchNearByProperties(request);

        long searchTime =
                System.currentTimeMillis() - searchStartTime;

        if (nearbyProperties == null || nearbyProperties.isEmpty()) {
            log.info("No nearby properties found.");
            log.info("Spatial search time: {} ms", searchTime);
            log.info("Total processing time: {} ms",
                    System.currentTimeMillis() - totalStartTime);

            return List.of();
        }

        log.info("Nearby properties found: {}", nearbyProperties.size());

        nearbyProperties.forEach(property ->
                log.info("Candidate Property ID: {}", property.propertyId())
        );

        log.info("Spatial search time: {} ms", searchTime);

        // Step 2: Convert to property candidates
        List<PropertyCandidateDto> propertyCandidates =
                nearbyProperties.stream()
                        .map(property ->
                                new PropertyCandidateDto(property.propertyId()))
                        .collect(Collectors.toList());

        // Step 3: Fetch transport details
        TransportRequestDto transportRequest =
                new TransportRequestDto(
                        request.latitude(),
                        request.longitude());

        long transportStartTime = System.currentTimeMillis();

        List<TransportResponseDto> transportResponse =
                transportService.calculateTransportDetails(
                        propertyCandidates, transportRequest);

        long transportTime =
                System.currentTimeMillis() - transportStartTime;

        // Step 4: Print transport results
        log.info("========== TRANSPORT DETAILS ==========");

        if (transportResponse == null || transportResponse.isEmpty()) {
            log.info("No nearby transport stations found.");
        } else {
            transportResponse.forEach(transport -> {
                log.info(
                        "Property ID: {}, Category ID: {}, Category: {}, Distance: {} meters",
                        transport.propertyId(),
                        transport.categoryId(),
                        transport.categoryName(),
                        transport.distanceInMeters()
                );
            });
        }

        log.info("Transport processing time: {} ms", transportTime);

        // Step 5: Total processing time
        log.info("Total processing time: {} ms",
                System.currentTimeMillis() - totalStartTime);

        log.info("========== PROXIMITY SEARCH COMPLETED ==========");

        // Existing return statement retained
        return Collections.emptyList();
    }
}