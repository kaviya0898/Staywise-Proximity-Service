package com.staywise.proximity_service.service.geoSpatialIndex;

import org.springframework.data.redis.domain.geo.GeoLocation;

import java.util.List;

public interface GeoSpatialIndexingServiceInterface {

    String getCellIndex(
            double latitude,
            double longitude,
            int resolution
    );

    List<String> getNeighbouringCells(
            String cellIndex,
            int k
    );

    GeoLocation getCellCenter(String cellIndex);
}
