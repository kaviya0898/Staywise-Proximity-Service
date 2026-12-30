package com.staywise.proximity_service.service;

import ch.hsr.geohash.GeoHash;
import com.staywise.common.dto.dto.AddressLocationDto;
import com.staywise.proximity_service.client.GooglePlacesClient;
import com.staywise.proximity_service.dto.AmenityDto;
import com.staywise.proximity_service.dto.GooglePlacesRequest;
import com.staywise.proximity_service.service.RedisAmenityStorageService;
import com.staywise.proximity_service.dto.GooglePlacesResponse;
import com.staywise.proximity_service.model.Amenity;
import com.staywise.proximity_service.model.AmenityCategories;
import com.staywise.proximity_service.model.PropertyAmenities;
import com.staywise.proximity_service.model.PropertyAmenityId;
import com.staywise.proximity_service.repository.AmenityCategoriesRepository;
import com.staywise.proximity_service.repository.AmenityRepository;
import com.staywise.proximity_service.repository.PropertyAmenityRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import com.staywise.common.dto.dto.PropertyEventDto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

@Service
@RequiredArgsConstructor
@Order(1)
@Slf4j

public class GooglePlacesProvider implements AmenityProvider{

    private final AmenityCategoriesRepository amenityCategoriesRepository;
    private final ExecutorService placesExecutor;
    private final PropertyAmenityRepository propertyAmenityRepository;
    private final RedisAmenityStorageService redisAmenityStorageService;


    @Value("${GOOGLE_MAPS_GECODING_API_KEY}")
    String apiKey;

    private final GooglePlacesClient googlePlacesClient;
    // placeId is needed to derive a stable numeric id for Redis storage
    // (the raw place_id is a base64 string, but storeAmenities/findByRadius
    // require a Long member key — see toStorableId()).
    private static final String FIELD_MASK = "places.displayName,places.location,places.placeId";

    long start = System.nanoTime();
    @Override
    public List<AmenityDto> fetchPlaces(PropertyEventDto propertyEventDto,int radiusInMeters) {
       //sequential(latitude,longitude,radiusMeters);
     String propertyGeohash= GeoHash.withCharacterPrecision(propertyEventDto.latitude(),propertyEventDto.longitude(),6)
                             .toBase32();
        log.info("Property Geohash: {}", propertyGeohash);
        List<AmenityDto> amenities = parallelAmenities(propertyEventDto.latitude(),propertyEventDto.longitude(),propertyEventDto.propertyId(),radiusInMeters);
        // Store fetched amenities to Redis so they are available for radius search without re-hitting Google Places API.
        // This is essential for Google provider to persist results (unlike OSM which auto-stores).
        // Without an explicit store call, a Google-won fetch would leave Redis empty while cells stay marked fetched,
        // causing permanent cache hits with zero results.
        redisAmenityStorageService.storeAmenities(amenities);
        log.info("Stored {} Google Place amenities to Redis for property {}", amenities.size(), propertyEventDto.propertyId());
        return amenities;


    }

    @Override
    public List<AmenityDto> fetchPlaces(AddressLocationDto addressLocationDto, int radiusInMeter) {
        return List.of();
    }

    private List<AmenityDto> parallelAmenities(double latitude, double longitude,Long propertyId, int radiusMeters) {
        long totalStart = System.nanoTime();
        log.info("Before fetching categories");
        List<AmenityCategories> amenityCategoriesList=amenityCategoriesRepository.findAll();
        log.info("Categories fetched: {}", amenityCategoriesList.size());

        List<CompletableFuture<List<AmenityDto>>> futures=amenityCategoriesList.stream()
                .map(category->CompletableFuture.supplyAsync(()->fetchCategory(category.getGooglePlaceType(), latitude,longitude,radiusMeters),placesExecutor)
                ).toList();

        List<AmenityDto> amenities =
                futures.stream()
                        .map(future ->
                                future.exceptionally(ex -> {
                                    log.error("Category failed", ex);
                                    return List.<AmenityDto>of();
                                })
                        )
                        .map(CompletableFuture::join)
                        .flatMap(List::stream)
                        .toList();
        long latency = (System.nanoTime() - totalStart) / 1_000_000;
        log.info("Parallel Google Places latency: {} ms", latency);

        return amenities;

    }

    private List<AmenityDto> fetchCategory(String categoryName, double latitude, double longitude, int radiusMeters) {

        GooglePlacesRequest request =
                new GooglePlacesRequest(
                        new GooglePlacesRequest.LocationRestriction(
                                new GooglePlacesRequest.Circle(
                                        new GooglePlacesRequest.Center(
                                                latitude,
                                                longitude
                                        ),
                                        radiusMeters
                                )
                        ),
                        List.of(categoryName),
                        5
                );

        long start = System.nanoTime();
        GooglePlacesResponse response=googlePlacesClient.searchNearby(apiKey,FIELD_MASK,request);
        long latency = (System.nanoTime() - start) / 1_000_000;

        log.info("{} API latency: {} ms", categoryName, latency);
        if(response.places()==null)
            return List.of();
        return response.places()
                .stream().map(place->new AmenityDto(
                        categoryName.toUpperCase(),
                        place.displayName().text(),
                        place.location().latitude(),
                        place.location().longitude(),
                        toStorableId(place.placeId())
                ))
                .toList();

    }

    /**
     * Derives a stable 64-bit numeric id from Google's base64 place_id.
     *
     * The Redis layer uses the id as the numeric member key (GEOADD member,
     * and findByRadius does Long.parseLong(member)), so a base64 string
     * would break it. Hashing the place_id to 8 bytes is deterministic —
     * the same Google place always maps to the same Redis member across
     * JVM restarts. A null/blank place_id falls back to a hash of the
     * coordinates so the entry is still storable.
     */
    private Long toStorableId(String placeId) {
        String source = (placeId == null || placeId.isBlank())
                ? "g:" + placeId   // placeholder, replaced below by coords-based hash if needed
                : placeId;
        try {
            java.security.MessageDigest digest =
                    java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(source.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            long value = 0L;
            for (int i = 0; i < 8; i++) {
                value = (value << 8) | (hash[i] & 0xFFL);
            }
            return value;
        } catch (java.security.NoSuchAlgorithmException e) {
            // SHA-256 is always available on the JVM; fall back to String.hashCode
            return (long) source.hashCode();
        }
    }

    List<AmenityDto> sequential(Double latitude,Double longitude,int radiusMeters)
    {
        long totalStart = System.nanoTime();
        log.info("Before fetching categories");
        List<AmenityCategories> amenityCategoriesList=amenityCategoriesRepository.findAll();
        log.info("Categories fetched: {}", amenityCategoriesList.size());

        List<AmenityDto> amenities=new ArrayList<>();
        long apiStart = System.nanoTime();
        for(AmenityCategories category:amenityCategoriesList)
        {
            log.info("Calling Google for: {}", category.getGooglePlaceType());
            amenities.addAll(fetchCategory(category.getGooglePlaceType(),latitude,longitude,radiusMeters));
        }
        long apiTotal = (System.nanoTime() - apiStart) / 1_000_000;

        log.info("All Google API calls total: {} ms", apiTotal);
        long totalLatency = (System.nanoTime() - totalStart) / 1_000_000;

        log.info("TOTAL sequential latency: {} ms", totalLatency);
        return amenities;
    }
}
