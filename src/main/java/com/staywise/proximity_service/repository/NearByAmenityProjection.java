package com.staywise.proximity_service.repository;

public interface NearByAmenityProjection {
    Long getPropertyId();
    Long getCategoryId();
    Long getAmenityId();

    String getAmenityName();

    String getCategoryName();

    Double getDistanceMeters();
}
