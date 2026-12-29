package com.staywise.proximity_service.client;

import com.staywise.proximity_service.config.OsmFeignConfig;
import com.staywise.proximity_service.dto.OverpassResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;


@FeignClient(
        name = "openstreetmap-client",
        url = "${staywise.places.osm.overpass-url}",
        configuration = OsmFeignConfig.class
)
public interface OpenStreetMapClient {

    @PostMapping(
            value = "/interpreter",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE
    )
    OverpassResponse query(@RequestBody Map<String, String> form);
}
