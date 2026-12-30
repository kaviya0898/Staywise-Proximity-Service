package com.staywise.proximity_service.config;

import feign.RequestInterceptor;
import feign.codec.EncodeException;
import feign.codec.Encoder;
import feign.RequestTemplate;
import org.springframework.context.annotation.Bean;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Map;


public class OsmFeignConfig {

    @Bean
    public Encoder osmFormEncoder() {
        // Encoder.encode is void: mutate the template in place, return nothing.
        return (object, bodyType, template) -> {
            if (!(object instanceof Map<?, ?> form)) {
                return;
            }

            StringBuilder encoded = new StringBuilder();
            boolean first = true;
            for (Map.Entry<?, ?> entry : form.entrySet()) {
                Object rawValue = entry.getValue();
                String value = rawValue instanceof Collection<?> coll
                        ? String.join(",", coll.stream().map(String::valueOf).toList())
                        : String.valueOf(rawValue);

                if (!first) {
                    encoded.append('&');
                }
                first = false;
                encoded.append(URLEncoder.encode(String.valueOf(entry.getKey()), StandardCharsets.UTF_8))
                        .append('=')
                        .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            }

            template.header("Content-Type", "application/x-www-form-urlencoded");
            template.body(encoded.toString().getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        };
    }

    @Bean
    public RequestInterceptor osmAcceptWildcard() {
        // 2-arg form: header(String name, String... values)
        return template -> template.header("Accept", "*/*");
    }
}
