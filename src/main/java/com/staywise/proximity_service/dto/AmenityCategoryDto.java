package com.staywise.proximity_service.dto;

public record AmenityCategoryDto(
        Long amenityId,
        String amenityName,
        String googlePlaceName
) {
}
