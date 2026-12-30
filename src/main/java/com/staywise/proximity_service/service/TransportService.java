package com.staywise.proximity_service.service;

import com.staywise.proximity_service.dto.PropertyCandidateDto;
import com.staywise.proximity_service.dto.TransportRequestDto;
import com.staywise.proximity_service.dto.TransportResponseDto;

import java.util.List;

public interface TransportService {

    List<TransportResponseDto> calculateTransportDetails(List<PropertyCandidateDto> candidates, TransportRequestDto request);
}
