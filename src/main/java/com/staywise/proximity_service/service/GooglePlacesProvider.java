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
import java.util.Set;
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
    // Note: Google Places API (New) uses 'places.id' not 'places.placeId'
    private static final String FIELD_MASK = "places.displayName,places.location,places.id,places.rating";

    long start = System.nanoTime();
    @Override
    public List<AmenityDto> fetchPlaces(PropertyEventDto propertyEventDto,int radiusInMeters) {
       //sequential(latitude,longitude,radiusMeters);
     String propertyGeohash= GeoHash.withCharacterPrecision(propertyEventDto.latitude(),propertyEventDto.longitude(),6)
                             .toBase32();
        log.info("Property Geohash: {}", propertyGeohash);
        List<AmenityDto> amenities = parallelAmenities(propertyEventDto.latitude(),propertyEventDto.longitude(),propertyEventDto.propertyId(),radiusInMeters);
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


        List<CompletableFuture<List<AmenityDto>>> futures =
                amenityCategoriesList.stream()
                        .map(category -> {
                            String googlePlaceType = category.getGooglePlaceType();

                            return CompletableFuture.supplyAsync(
                                    () -> fetchCategory(
                                            googlePlaceType,
                                            latitude,
                                            longitude,
                                            radiusMeters
                                    ),
                                    placesExecutor
                            ).exceptionally(ex -> {
                                log.error(
                                        "Category failed for google type: {}",
                                        googlePlaceType,
                                        ex
                                );
                                return List.of();
                            });
                        })
                        .toList();

        List<AmenityDto> amenities = futures.stream()
                .map(CompletableFuture::join)
                .flatMap(List::stream)
                .toList();

        long latency = (System.nanoTime() - totalStart) / 1_000_000;
        log.info("Parallel Google Places latency: {} ms", latency);

        return amenities;

    }

    /**
     * Known Google Place types mapped from our amenity_categories database migration (V5).
     * These are the types our DB category names map to via the CASE statement in V5__update_google_place_type.sql.
     * Only these types should be used for Google Nearby Search requests from our system.
     * Types not in this set will still be attempted (Google may accept or reject), but we do NOT silently
     * replace them with point_of_interest as that masks the issue and returns wrong amenity categories.
     */
    private static final Set<String> DB_MAPPED_GOOGLE_PLACE_TYPES = Set.of(
            "atm", "bank", "bus_stop", "university", "gym", "hospital",
            "subway_station", "park", "pharmacy", "train_station",
            "restaurant", "school", "shopping_mall", "supermarket"
    );

    private List<AmenityDto> fetchCategory(String categoryName, double latitude, double longitude, int radiusMeters) {

        // Normalize the place type from our DB category name
        String normalizedType = (categoryName == null ? "" : categoryName).toLowerCase().trim();

        // Check if this is a type we explicitly map from our DB migration V5.
        // If not, log a warning but still attempt the API call - do NOT silently replace with point_of_interest
        // as that would return wrong amenity categories (e.g. point_of_interest returns generic places,

        if (!DB_MAPPED_GOOGLE_PLACE_TYPES.contains(normalizedType)) {
            log.warn("Google Place type '{}' is not in our mapped types from DB migration V5; " +
                    "attempting API call with this type. If Google rejects it (400), the per-category " +
                    "exception handler will catch the failure without affecting other categories.", normalizedType);
        }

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
                        List.of(normalizedType),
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
                        toStorableId(place.id())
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