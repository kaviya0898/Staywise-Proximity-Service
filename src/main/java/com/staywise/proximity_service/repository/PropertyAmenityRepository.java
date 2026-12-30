package com.staywise.proximity_service.repository;


import com.staywise.proximity_service.model.PropertyAmenities;
import com.staywise.proximity_service.model.PropertyAmenityId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PropertyAmenityRepository extends JpaRepository<PropertyAmenities, PropertyAmenityId> {
    List<PropertyAmenities> findByGeoHash(String propertyGeohash);

    List<PropertyAmenities> findByGeoHashIn(List<String> candidates);

    List<PropertyAmenities> findById_PropertyIdIn(List<Long> propertyIds);

    @Query(value = """
    SELECT
        pa.property_id AS propertyId,
        a.amenity_id AS amenityId,
        a.amenity_name AS amenityName,
        ac.category_id AS categoryId,
        ac.category_name AS categoryName,
        pa.distance_meters AS distanceMeters
    FROM property_amenities pa
    JOIN amenities a
        ON a.amenity_id = pa.amenity_id
    JOIN amenity_categories ac
        ON ac.category_id = a.category_id
    WHERE pa.property_id IN (:propertyIds)
      AND pa.distance_meters <= :maxDistanceMeters
    """, nativeQuery = true)
    List<NearByAmenityProjection> findNearbyAmenitiesForProperties(
            @Param("propertyIds") List<Long> propertyIds,
            @Param("maxDistanceMeters") double maxDistanceMeters
    );
}
