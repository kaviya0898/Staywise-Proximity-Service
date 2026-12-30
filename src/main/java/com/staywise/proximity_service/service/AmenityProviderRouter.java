package com.staywise.proximity_service.service;

import com.staywise.common.dto.dto.PropertyEventDto;
import com.staywise.proximity_service.dto.AmenityDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Routes an amenity-fetch request through every registered
 * {@link AmenityProvider} in @Order sequence until one succeeds.
 *
 * Spring injects ALL AmenityProvider beans as a List, already sorted
 * by their @Order value (lowest first):
 *     [ OsmPlacesProvider(1), GooglePlacesProvider(2), ... ]
 *
 * Adding a new provider later requires only a new class implementing
 * AmenityProvider with an @Order(n) — no changes here, no factory.
 *
 * Fallback rules:
 *   - provider throws              → log + move to next
 *   - provider returns empty list  → log + move to next
 *   - provider returns non-empty   → return immediately, stop
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AmenityProviderRouter {

    private final List<AmenityProvider> providers;

    public List<AmenityDto> fetch(PropertyEventDto propertyEventDto, int radiusInMeters) {
        if (providers == null || providers.isEmpty()) {
            log.warn("No AmenityProvider implementations registered");
            return List.of();
        }

        for (AmenityProvider provider : providers) {
            String name = provider.getClass().getSimpleName();
            try {
                List<AmenityDto> result = provider.fetchPlaces(propertyEventDto, radiusInMeters);

                if (result != null && !result.isEmpty()) {
                    log.info("Provider [{}] returned {} amenities — using this result",
                            name, result.size());
                    return result;
                }

                log.info("Provider [{}] returned EMPTY ({}) — trying next provider",
                        name, result == null ? "null" : result.size());
            } catch (Exception e) {
                log.warn("Provider [{}] FAILED — trying next provider. Cause: {}",
                        name, e.getMessage(), e);
            }
        }

        log.warn("All providers failed or returned empty for propertyId={}",
                propertyEventDto.propertyId());
        return List.of();
    }
}
