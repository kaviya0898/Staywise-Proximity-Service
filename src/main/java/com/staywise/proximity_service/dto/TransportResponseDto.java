package com.staywise.proximity_service.dto;

public record TransportResponseDto(   Long propertyId,
                                      Long categoryId,
                                      String categoryName,
                                      double distanceInMeters) {
}
