package com.staywise.proximity_service.config;

import com.uber.h3core.H3Core;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * Exposes a single shared {@link H3Core} instance as a bean so the H3
 * services can inject it. {@code H3Core} is not a Spring type, so it is
 * created here via its factory method. Per-call resolution arguments on
 * the H3 APIs override the context resolution, so one bean serves all.
 */
@Configuration
public class H3Config {

    @Bean
    public H3Core h3Core() throws IOException {
        return H3Core.newInstance();
    }
}
