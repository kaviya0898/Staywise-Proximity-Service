package com.staywise.proximity_service.dto;

import lombok.Builder;

@Builder
public record NearByPropertiesResponse(Long propertyId,Double distanceInMeters) {
}
