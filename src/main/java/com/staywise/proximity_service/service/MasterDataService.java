package com.staywise.proximity_service.service;

import com.staywise.proximity_service.apiResponse.ApiResponse;
import com.staywise.proximity_service.dto.AmenityCategoryDto;
import com.staywise.proximity_service.repository.AmenityCategoriesRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MasterDataService {

    private final AmenityCategoriesRepository amenityCategoriesRepository;


    public List<AmenityCategoryDto>getAmenities() {

        return amenityCategoriesRepository.findAll().stream()
                .map(amenity->new AmenityCategoryDto(amenity.getCategoryId(), amenity.getCategoryName(), amenity.getGooglePlaceType()))
                .toList();
    }
}
