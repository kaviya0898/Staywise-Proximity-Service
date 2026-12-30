package com.staywise.proximity_service.controller;

import com.staywise.common.dto.dto.ProximityPropertyDto;
import com.staywise.common.dto.dto.ProximitySearchRequestDto;
import com.staywise.proximity_service.apiResponse.ApiResponse;
import com.staywise.proximity_service.dto.NearByPropertiesResponse;
import com.staywise.proximity_service.dto.TransportResponseDto;
import com.staywise.proximity_service.service.ProximitySearchOrchestrator;
import com.staywise.proximity_service.service.SpatialSearchService;
import com.staywise.proximity_service.service.TransportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;

@RequiredArgsConstructor
@RestController
@Slf4j
public class ProximitySearchController {


    private final ProximitySearchOrchestrator proximitySearchOrchestrator;
    @PostMapping("/v1/proximity/search")
    public ResponseEntity<List<ProximityPropertyDto>>getCandidateProperties(@RequestBody ProximitySearchRequestDto searchRequestDto)
    {

        log.info("Received proximity search request with criteria: {}", searchRequestDto);
        List<ProximityPropertyDto> nearByPropertiesResponses=proximitySearchOrchestrator.search(searchRequestDto);
        log.info("Search completed. Found {} properties", nearByPropertiesResponses != null ? nearByPropertiesResponses.size() : 0);
        return ResponseEntity.ok(Collections.emptyList());

   }
}
