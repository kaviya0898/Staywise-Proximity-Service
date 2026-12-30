package com.staywise.proximity_service.service;

import com.staywise.common.dto.dto.ProximityPropertyDto;
import com.staywise.common.dto.dto.ProximitySearchRequestDto;
import com.staywise.proximity_service.dto.NearByPropertiesResponse;

import java.util.List;

public interface SpatialSearchService {

    List<NearByPropertiesResponse> searchNearByProperties(ProximitySearchRequestDto proximitySearchRequestDto);
}
