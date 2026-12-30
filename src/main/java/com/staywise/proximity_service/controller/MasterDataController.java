package com.staywise.proximity_service.controller;

import com.staywise.proximity_service.apiResponse.ApiResponse;
import com.staywise.proximity_service.dto.AmenityCategoryDto;
import com.staywise.proximity_service.service.MasterDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/proximity")
public class MasterDataController {

    private final MasterDataService masterDataService;

    @GetMapping("/amenities")
    public ResponseEntity<ApiResponse<List<AmenityCategoryDto>>> getAmenities(@RequestHeader("X-User-Id") String userId)
    {
        List<AmenityCategoryDto> amenityCategoryList=masterDataService.getAmenities();
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>("Amenity categories",amenityCategoryList,HttpStatus.OK.value()));
    }
}
 