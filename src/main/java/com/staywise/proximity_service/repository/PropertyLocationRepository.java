package com.staywise.proximity_service.repository;

import com.staywise.proximity_service.model.PropertyLocation;
import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PropertyLocationRepository extends JpaRepository<PropertyLocation,Long> {
    @Query(value = """
    SELECT
        pl.property_id AS propertyId,
        ST_Y(pl.location) AS latitude,
        ST_X(pl.location) AS longitude,
        ST_Distance_Sphere(pl.location, ST_GeomFromText(CONCAT('POINT(', :longitude, ' ', :latitude, ')'), 4326)) AS distanceMeters
    FROM property_locations pl
    WHERE ST_Distance_Sphere(pl.location, ST_GeomFromText(CONCAT('POINT(', :longitude, ' ', :latitude, ')'), 4326)) <= (:radius * 1000)
    ORDER BY distanceMeters ASC
    """, nativeQuery = true)
    List<NearByPropertyProjection> findNearByProperties(
            @Param("latitude") Double latitude,
            @Param("longitude") Double longitude,
            @Param("radius") Double radius
    );

    @Modifying
    @Transactional
    @Query(value = """
    INSERT INTO property_locations
        (property_id, location, created_at, updated_at)
    VALUES
        (
            :propertyId,
            ST_GeomFromText(
                CONCAT('POINT(', :longitude, ' ', :latitude, ')')
            ),
            CURRENT_TIMESTAMP,
            CURRENT_TIMESTAMP
        )
    ON DUPLICATE KEY UPDATE
        location = ST_GeomFromText(
            CONCAT('POINT(', :longitude, ' ', :latitude, ')')
        ),
        updated_at = CURRENT_TIMESTAMP
    """, nativeQuery = true)
    void upsertPropertyLocation(
            @Param("propertyId") Long propertyId,
            @Param("latitude") Double latitude,
            @Param("longitude") Double longitude
    );
}
