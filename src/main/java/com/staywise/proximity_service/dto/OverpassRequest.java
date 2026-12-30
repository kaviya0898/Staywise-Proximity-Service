package com.staywise.proximity_service.dto;

/**
 * Request body for api.overpass.ch — the commercial proxy expects JSON, not form-encoded.
 */
public record OverpassRequest(String data) {
}
