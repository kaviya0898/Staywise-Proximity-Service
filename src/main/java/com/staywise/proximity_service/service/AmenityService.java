package com.staywise.proximity_service.service;

import ch.hsr.geohash.BoundingBox;
import ch.hsr.geohash.GeoHash;
import ch.hsr.geohash.util.BoundingBoxGeoHashIterator;
import ch.hsr.geohash.util.TwoGeoHashBoundingBox;
import com.staywise.common.dto.dto.PropertyEventDto;
import com.staywise.proximity_service.dto.AmenityDto;
import com.staywise.proximity_service.dto.NearbyAmenityDto;
import com.staywise.proximity_service.model.Amenity;
import com.staywise.proximity_service.model.AmenityCategories;
import com.staywise.proximity_service.model.PropertyAmenityId;
import com.staywise.proximity_service.model.PropertyAmenities;
import com.staywise.proximity_service.repository.AmenityCategoriesRepository;
import com.staywise.proximity_service.repository.AmenityRepository;
import com.staywise.proximity_service.repository.PropertyAmenityRepository;
import com.staywise.proximity_service.repository.PropertyLocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class AmenityService {

    private static final int GEOHASH_PRECISION = 5;

    private final AmenityCategoriesRepository amenityCategoriesRepository;
    private final AmenityRepository amenityRepository;
    private final PropertyAmenityRepository propertyAmenityRepository;
    private final AmenityProviderRouter amenityProviderRouter;
    private final PropertyLocationRepository propertyLocationRepository;

    // =========================================================
    // SAVE AMENITIES
    // =========================================================

    public void saveAmenities(List<AmenityDto> propertyAmenities, PropertyEventDto propertyEventDto) {

        log.info("saveAmenities START -> propertyId={}, amenityCount={}", propertyEventDto.propertyId(), propertyAmenities.size());

        String propertyGeohash = GeoHash.withCharacterPrecision(propertyEventDto.latitude(), propertyEventDto.longitude(), GEOHASH_PRECISION).toBase32();

        List<PropertyAmenities> amenitiesToSave = new ArrayList<>();

        for (AmenityDto dto : propertyAmenities) {

            AmenityCategories category = amenityCategoriesRepository.findByGooglePlaceType(dto.categoryName()).orElseThrow(() -> new RuntimeException("Category not found: " + dto.categoryName()));

            Amenity amenity = amenityRepository.findByAmenityNameAndCategory_CategoryId(dto.amenityName(), category.getCategoryId()).orElseGet(() -> {

                Amenity newAmenity = new Amenity();

                newAmenity.setAmenityName(dto.amenityName());
                newAmenity.setCategory(category);
                newAmenity.setLatitude(dto.latitude());
                newAmenity.setLongitude(dto.longitude());
                newAmenity.setCreatedAt(LocalDateTime.now());
                newAmenity.setUpdatedAt(LocalDateTime.now());

                return amenityRepository.save(newAmenity);
            });

            double distance = calculateDistance(propertyEventDto.latitude(), propertyEventDto.longitude(), dto.latitude(), dto.longitude());

            PropertyAmenityId propertyAmenityId = new PropertyAmenityId(propertyEventDto.propertyId(), amenity.getAmenityId());

            PropertyAmenities propertyAmenity = new PropertyAmenities();

            propertyAmenity.setId(propertyAmenityId);
            propertyAmenity.setDistanceMeters(distance);
            propertyAmenity.setGeoHash(propertyGeohash);

            amenitiesToSave.add(propertyAmenity);
        }

        if (!amenitiesToSave.isEmpty()) {
            propertyAmenityRepository.saveAll(amenitiesToSave);
        }

        log.info("saveAmenities completed -> propertyId={}", propertyEventDto.propertyId());
    }

    // =========================================================
    // HAVERSINE DISTANCE
    // =========================================================

    private double calculateDistance(Double propertyLatitude, Double propertyLongitude, Double amenityLatitude, Double amenityLongitude) {

        final double EARTH_RADIUS = 6371000;

        double latitudeDistance = Math.toRadians(amenityLatitude - propertyLatitude);

        double longitudeDistance = Math.toRadians(amenityLongitude - propertyLongitude);

        double a = Math.sin(latitudeDistance / 2) * Math.sin(latitudeDistance / 2) + Math.cos(Math.toRadians(propertyLatitude)) * Math.cos(Math.toRadians(amenityLatitude)) * Math.sin(longitudeDistance / 2) * Math.sin(longitudeDistance / 2);

        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

        return EARTH_RADIUS * c;
    }

    // =========================================================
    // GET AMENITIES
    // =========================================================

    public List<NearbyAmenityDto> getAmenities(PropertyEventDto propertyEventDto, int radius) {

        log.info("getAmenities START -> propertyId={}, radius={}m", propertyEventDto.propertyId(), radius);

        // 1. Property GeoHash

        String propertyGeohash = GeoHash.withCharacterPrecision(propertyEventDto.latitude(), propertyEventDto.longitude(), GEOHASH_PRECISION).toBase32();

        // 2. Get Candidate GeoHashes

        List<String> candidates = getCandidates(propertyEventDto.latitude(), propertyEventDto.longitude(), radius);

        // Ensure property's own GeoHash is included

        if (!candidates.contains(propertyGeohash)) {
            candidates.add(propertyGeohash);
        }

        log.info("Property GeoHash -> {}", propertyGeohash);

        log.info("Candidate GeoHashes -> count={}, values={}", candidates.size(), candidates);

        // 3. Search DB using GeoHash

        List<PropertyAmenities> cachedMappings = propertyAmenityRepository.findByGeoHashIn(candidates);

        log.info("PropertyAmenity DB result -> count={}", cachedMappings.size());

        List<NearbyAmenityDto> result;

        // =====================================================
        // CACHE MISS
        // =====================================================

        if (cachedMappings.isEmpty()) {

            log.info("CACHE MISS -> propertyId={}, Calling Places API", propertyEventDto.propertyId());

            // Fetch amenities from Places API

            List<AmenityDto> fetchedAmenityDtos = amenityProviderRouter.fetch(propertyEventDto, radius);

            log.info("Places API returned {} amenities", fetchedAmenityDtos.size());

            // Save amenities and property mappings

            saveAmenities(fetchedAmenityDtos, propertyEventDto);

            // Retrieve saved mappings

            List<PropertyAmenities> savedMappings = propertyAmenityRepository.findByGeoHashIn(candidates);

            List<Long> amenityIds = savedMappings.stream().map(mapping -> mapping.getId().getAmenityId()).distinct().toList();

            List<Amenity> fetchedAmenities = amenityRepository.findAllById(amenityIds);

            // Convert to response DTO

            result = mapToNearbyAmenities(fetchedAmenities, propertyEventDto.latitude(), propertyEventDto.longitude(), radius);

            log.info("Cache MISS nearby amenities -> count={}", result.size());
        }

        // =====================================================
        // CACHE HIT
        // =====================================================

        else {

            log.info("CACHE HIT -> Found {} PropertyAmenity records", cachedMappings.size());

            // Get unique Amenity IDs

            List<Long> amenityIds = cachedMappings.stream().map(mapping -> mapping.getId().getAmenityId()).distinct().toList();

            log.info("Unique Amenity IDs -> count={}, ids={}", amenityIds.size(), amenityIds);

            // Get Amenities

            List<Amenity> propertyAmenities = amenityRepository.findAllById(amenityIds);

            log.info("Amenities fetched from DB -> count={}", propertyAmenities.size());

            // Calculate exact distance and filter by radius

            result = mapToNearbyAmenities(propertyAmenities, propertyEventDto.latitude(), propertyEventDto.longitude(), radius);

            log.info("Nearby amenities within {}m -> count={}", radius, result.size());

            // Save Property-Amenity mappings in batch

            List<PropertyAmenities> cachedMappingsToSave = new ArrayList<>();

            for (NearbyAmenityDto dto : result) {

                PropertyAmenities propertyAmenity = new PropertyAmenities();

                propertyAmenity.setId(new PropertyAmenityId(propertyEventDto.propertyId(), dto.amenityId()));

                propertyAmenity.setGeoHash(propertyGeohash);

                propertyAmenity.setDistanceMeters(dto.distanceMeters());

                cachedMappingsToSave.add(propertyAmenity);
            }

            if (!cachedMappingsToSave.isEmpty()) {

                propertyAmenityRepository.saveAll(cachedMappingsToSave);

                log.info("Saved {} cached mappings", cachedMappingsToSave.size());
            }
        }

        // Update Property Location

        propertyLocationRepository.upsertPropertyLocation(propertyEventDto.propertyId(), propertyEventDto.latitude(), propertyEventDto.longitude());

        log.info("PropertyLocation upsert completed -> propertyId={}", propertyEventDto.propertyId());

        log.info("getAmenities END -> propertyId={}", propertyEventDto.propertyId());

        return result;
    }

    // =========================================================
    // GEOHASH CANDIDATES
    // =========================================================

    private List<String> getCandidates(Double latitude, Double longitude, int radiusMeters) {

        double latDelta = radiusMeters / 111000.0;

        double longitudeCosine = Math.cos(Math.toRadians(latitude));

        if (Math.abs(longitudeCosine) < 1.0E-10) {
            longitudeCosine = 1.0E-10;
        }

        double lngDelta = radiusMeters / (111000.0 * longitudeCosine);

        BoundingBox bbox = new BoundingBox(latitude - latDelta, latitude + latDelta, longitude - lngDelta, longitude + lngDelta);

        TwoGeoHashBoundingBox twoHashes = TwoGeoHashBoundingBox.withCharacterPrecision(bbox, GEOHASH_PRECISION);

        Set<String> candidateGeohashes = new HashSet<>();

        BoundingBoxGeoHashIterator iterator = new BoundingBoxGeoHashIterator(twoHashes);

        while (iterator.hasNext()) {
            candidateGeohashes.add(iterator.next().toBase32());
        }

        log.debug("Generated {} candidate GeoHashes", candidateGeohashes.size());

        return new ArrayList<>(candidateGeohashes);
    }

    // =========================================================
    // MAP AMENITIES TO RESPONSE DTO
    // =========================================================

    private List<NearbyAmenityDto> mapToNearbyAmenities(List<Amenity> amenities, Double latitude, Double longitude, int radius) {

        return amenities.stream().map(amenity -> {

            double distance = calculateDistance(latitude, longitude, amenity.getLatitude(), amenity.getLongitude());

            return new NearbyAmenityDto(amenity.getAmenityId(), amenity.getAmenityName(), amenity.getCategory().getCategoryName(), distance);
        }).filter(dto -> dto.distanceMeters() <= radius).toList();
    }
}
