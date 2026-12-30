package com.staywise.proximity_service.service;

import com.staywise.common.dto.dto.AddressLocationDto;
import com.staywise.common.dto.dto.PropertyEventDto;
import com.staywise.proximity_service.client.OpenStreetMapClient;
import com.staywise.proximity_service.dto.AmenityDto;
import com.staywise.proximity_service.dto.OverpassElement;
import com.staywise.proximity_service.dto.OverpassResponse;
import com.staywise.proximity_service.model.ProviderAmenityTagRule;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Order(2)
@Slf4j
public class OsmPlacesProvider implements AmenityProvider {

    private static final String PROVIDER = "OSM";
    private static final String UNKNOWN_CATEGORY = "UNKNOWN";

    private final OpenStreetMapClient openStreetMapClient;
    private final ProviderAmenityTagRuleService tagRuleService;
    private final RedisAmenityStorageService redisAmenityStorageService;

    // Called by AmenityService — extract coordinates and run the Overpass lookup
    @Override
    public List<AmenityDto> fetchPlaces(PropertyEventDto propertyEventDto, int radiusInMeter)
    {
        log.info("OSM fetchPlaces(PropertyEventDto) -> propertyId={}, lat={}, lng={}, radius={}m",
                propertyEventDto.propertyId(),
                propertyEventDto.latitude(),
                propertyEventDto.longitude(),
                radiusInMeter);
        return fetchByCoordinates(
                propertyEventDto.latitude(),
                propertyEventDto.longitude(),
                radiusInMeter
        );
    }

    // Called via TestController or other flows using AddressLocationDto
    @Override
    public List<AmenityDto> fetchPlaces(AddressLocationDto addressLocationDto, int radiusInMeter) {
        validateLocation(addressLocationDto, radiusInMeter);
        return fetchByCoordinates(
                addressLocationDto.latitude(),
                addressLocationDto.longitude(),
                radiusInMeter
        );
    }

    // =========================================================
    // CORE OVERPASS LOGIC
    // =========================================================

    private List<AmenityDto> fetchByCoordinates(double latitude, double longitude, int radiusInMeter) {

        if (radiusInMeter <= 0) {
            throw new IllegalArgumentException("Radius must be greater than zero");
        }

        Map<Long, Map<Integer, List<ProviderAmenityTagRule>>> groupedRules =
                tagRuleService.getRulesGroupedByCategory(PROVIDER);

        if (groupedRules == null || groupedRules.isEmpty()) {
            log.warn("No active {} amenity tag rules found", PROVIDER);
            return List.of();
        }

        String query = buildOverpassQuery(latitude, longitude, radiusInMeter, groupedRules);

        if (query.isBlank()) {
            log.warn("No valid Overpass query could be built from active OSM rules");
            return List.of();
        }

        log.info("Overpass query:\n{}", query);

        OverpassResponse response;
        try {
            // OsmFeignConfig's form encoder turns this Map into a proper
            // application/x-www-form-urlencoded body: data=<url-encoded query>
            // — exactly the shape the Overpass API (and curl) expects.
            Map<String, String> form = Map.of("data", query);
            response = openStreetMapClient.query(form);
        } catch (FeignException e) {
            // RETHROW so AmenityProviderRouter sees a real failure and can
            // fall back to the next provider. Returning List.of() here would
            // make "OSM is down" look identical to "no amenities nearby".
            log.error("Overpass API call failed: status={}, body={}",
                    e.status(),
                    e.contentUTF8(), e);
            throw e;
        }

        if (response == null || response.elements() == null || response.elements().isEmpty()) {
            log.warn("Overpass returned no elements for the given query");
            return List.of();
        }

        log.info("Overpass returned {} elements", response.elements().size());

        List<AmenityDto> result = new ArrayList<>();

        for (OverpassElement element : response.elements()) {
            Map<String, String> tags = element.tags();

            String matchedCategory = findMatchedCategory(tags, groupedRules);
            if (matchedCategory == null) {
                continue;
            }

            AmenityDto dto = mapToAmenityDto(element, matchedCategory);
            if (dto != null) {
                result.add(dto);
            }
        }

        log.info("OSM mapped {} amenities from Overpass response", result.size());

        // Persist every fetched OSM amenity into the Redis geo index
        // so it can be radius-searched without re-hitting Overpass.
        redisAmenityStorageService.storeAmenities(result);

        return result;
    }

    // =========================================================
    // HELPERS
    // =========================================================

    private void validateLocation(AddressLocationDto location, int radiusInMeter) {
        if (location == null) {
            throw new IllegalArgumentException("Address location cannot be null");
        }
        if (location.latitude() == null || location.longitude() == null) {
            throw new IllegalArgumentException("Latitude and longitude are required");
        }
        double latitude = location.latitude();
        double longitude = location.longitude();
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90 || latitude > 90
                || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Invalid latitude or longitude");
        }
    }

    // Find which category a tag map matches — OR between rule groups, AND within a group
    private String findMatchedCategory(
            Map<String, String> tags,
            Map<Long, Map<Integer, List<ProviderAmenityTagRule>>> groupedRules
    ) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        for (Map<Integer, List<ProviderAmenityTagRule>> categoryRules : groupedRules.values()) {
            for (List<ProviderAmenityTagRule> ruleGroup : categoryRules.values()) {
                if (!isValidRuleGroup(ruleGroup)) {
                    continue;
                }
                boolean groupMatched = ruleGroup.stream()
                        .allMatch(rule ->
                                Objects.equals(tags.get(rule.getTagKey()), rule.getTagValue()));
                if (groupMatched) {
                    return resolveCategoryName(ruleGroup);
                }
            }
        }
        return null;
    }

    // Build Overpass QL — nodes only (most OSM amenities are mapped as nodes)
    private String buildOverpassQuery(
            double latitude,
            double longitude,
            int radiusInMeter,
            Map<Long, Map<Integer, List<ProviderAmenityTagRule>>> groupedRules
    ) {
        StringBuilder selectors = new StringBuilder();

        for (Map<Integer, List<ProviderAmenityTagRule>> categoryRules : groupedRules.values()) {
            if (categoryRules == null || categoryRules.isEmpty()) {
                continue;
            }
            for (List<ProviderAmenityTagRule> ruleGroup : categoryRules.values()) {
                if (!isValidRuleGroup(ruleGroup)) {
                    continue;
                }
                appendElementQuery(selectors, "node", latitude, longitude, radiusInMeter, ruleGroup);
            }
        }

        if (selectors.length() == 0) {
            return "";
        }

        // 10s instead of 25s: a slow Overpass round-trip should fail fast and let
        // the AmenityProviderRouter fall through to the next provider instead of
        // stalling the whole request.
        return "[out:json][timeout:10];\n"
                + "(\n"
                + selectors
                + ");\n"
                + "out center;\n";
    }

    // Append one rule group's conditions for a given element type
    private void appendElementQuery(
            StringBuilder query,
            String elementType,
            double latitude,
            double longitude,
            int radiusInMeter,
            List<ProviderAmenityTagRule> rules
    ) {
        query.append(elementType)
                .append("(around:")
                .append(radiusInMeter)
                .append(",")
                .append(String.format(Locale.ROOT, "%.7f", latitude))
                .append(",")
                .append(String.format(Locale.ROOT, "%.7f", longitude))
                .append(")");

        for (ProviderAmenityTagRule rule : rules) {
            query.append("[\"")
                    .append(escapeOverpassValue(rule.getTagKey()))
                    .append("\"=\"")
                    .append(escapeOverpassValue(rule.getTagValue()))
                    .append("\"]");
        }
        query.append(";\n");
    }

    // Extract coordinates (node lat/lon, or way/relation center)
    private double[] getCoordinates(OverpassElement element) {
        if (element.lat() != null && element.lon() != null) {
            return new double[]{element.lat(), element.lon()};
        }
        if (element.center() != null
                && element.center().lat() != null
                && element.center().lon() != null) {
            return new double[]{element.center().lat(), element.center().lon()};
        }
        return null;
    }

    private AmenityDto mapToAmenityDto(OverpassElement element, String categoryName) {
        double[] coordinates = getCoordinates(element);
        if (coordinates == null) {
            return null;
        }
        Map<String, String> tags = element.tags();
        String amenityName = (tags != null) ? tags.get("name") : null;
        if (amenityName == null || amenityName.isBlank()) {
            amenityName = "Unnamed " + categoryName;
        }
        return new AmenityDto(categoryName, amenityName, coordinates[0], coordinates[1], element.id());
    }

    private String escapeOverpassValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("OSM tag key/value cannot be null");
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String resolveCategoryName(List<ProviderAmenityTagRule> rules) {
        if (rules == null) {
            return UNKNOWN_CATEGORY;
        }
        return rules.stream()
                .filter(Objects::nonNull)
                .map(ProviderAmenityTagRule::getCategory)
                .filter(Objects::nonNull)
                .map(cat -> cat.getGooglePlaceType())
                .filter(this::hasText)
                .findFirst()
                .orElse(UNKNOWN_CATEGORY);
    }

    private boolean isValidRuleGroup(List<ProviderAmenityTagRule> rules) {
        return rules != null
                && !rules.isEmpty()
                && rules.stream().allMatch(rule ->
                rule != null
                        && hasText(rule.getTagKey())
                        && hasText(rule.getTagValue()));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
