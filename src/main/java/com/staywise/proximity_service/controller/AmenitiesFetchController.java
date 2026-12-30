package com.staywise.proximity_service.controller;


import com.staywise.common.dto.dto.*;
import com.staywise.proximity_service.service.AmenityOrchestratorService;
import com.staywise.proximity_service.service.geoSpatialIndex.H3SpatialIndexService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RequiredArgsConstructor
@RestController
@Slf4j
@RequestMapping("/v1/proximity")
public class AmenitiesFetchController {

    private final AmenityOrchestratorService amenityOrchestratorService;

    @PostMapping("/amenities-fetch")
    public ResponseEntity<List<ProximityAmenityResponse>> getAmenitiesDetails(@RequestBody ProximityRequestDto requestDto)
    {
        log.info("Property-based amenities fetch request -> {}", requestDto);
        List<ProximityAmenityResponse> response =
                amenityOrchestratorService.getAmenities(requestDto);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/amenities-fetch/address")
    public ResponseEntity<List<ProximityAmenityResponse>> getAmenitiesByAddress(@RequestBody ProximityAddressRequestDTo requestDto)
    {
        return ResponseEntity.ok(List.of());
    }
}
