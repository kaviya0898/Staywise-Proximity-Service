package com.staywise.proximity_service.dto;

public record NearbyAmenityDto(Long amenityId,
                                String amenityName,
                                Long categoryId,
                                String categoryName,
                                Double latitude,
                                Double longitude,
                                double distanceMeters) {
}
