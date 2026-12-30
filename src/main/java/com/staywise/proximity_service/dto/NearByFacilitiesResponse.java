package com.staywise.proximity_service.dto;

import com.staywise.common.dto.dto.NearByFacilityDto;

import java.util.List;

public record NearByFacilitiesResponse(List<NearByFacilityDto> nearByFacilities) {
}
