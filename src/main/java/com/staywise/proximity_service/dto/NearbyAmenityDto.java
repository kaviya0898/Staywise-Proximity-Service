package com.staywise.proximity_service.dto;

public record NearbyAmenityDto(Long amenityId,String amenityName,
                               String categoryName,double distanceMeters) {
}
