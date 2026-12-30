package com.staywise.proximity_service.repository;

public interface NearByPropertyProjection {

    Long getPropertyId();

    Double getDistanceMeters();

    Double getLatitude();

    Double getLongitude();
}
