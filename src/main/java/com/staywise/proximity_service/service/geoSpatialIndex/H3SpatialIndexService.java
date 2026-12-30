package com.staywise.proximity_service.service.geoSpatialIndex;

import com.google.maps.model.LatLng;
import com.uber.h3core.H3Core;
import com.uber.h3core.util.GeoCoord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.domain.geo.GeoLocation;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
@Slf4j
@RequiredArgsConstructor
public class H3SpatialIndexService implements GeoSpatialIndexingServiceInterface {

    private final H3Core h3;


    @Override
    public String getCellIndex(double latitude, double longitude, int resolution) {
        return h3.geoToH3Address(latitude, longitude, resolution);
    }

    @Override
    public List<String> getNeighbouringCells(String cellIndex, int k) {
        return h3.kRing(cellIndex, k);
    }

    @Override
    public GeoLocation getCellCenter(String cellIndex) {
        GeoCoord center = h3.h3ToGeo(cellIndex);

        return new GeoLocation(
                cellIndex,
                new Point(center.lng, center.lat)
        );
    }
}
